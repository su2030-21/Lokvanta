"""
Department classifier training (TF-IDF word+char n-grams -> LinearSVC -> sigmoid calibration).

Input text is ONLY what the service receives at inference (a short complaint title/description). The raw BBMP
export has no citizen free text, so "Sub Category" (a title-like label, 2020-2026 rows) stands in as training text;
"Staff Remarks" is NOT used because it is written after routing (label leakage).

Training set: UNIQUE (text, label) pairs up to 2024 plus seed phrases (each once, not x50), calibrated with 3-fold
sigmoid calibration, so no duplicated text sits in both a fit and a calibration fold. 2025/2026 rows are secondary checks. The real quality gate is
ml/eval/gold.csv (hand-labelled, never trained on): train.py exits non-zero if it fails the floors below.

Writes ml/model.joblib and ml/model.meta.json (commit the meta: it pins the model's SHA-256 for the service).
"""

from __future__ import annotations

import hashlib
import json
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path

import joblib
import numpy as np
import pandas as pd
import sklearn
from sklearn.calibration import CalibratedClassifierCV
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.metrics import classification_report, confusion_matrix, f1_score, precision_recall_fscore_support
from sklearn.pipeline import FeatureUnion, Pipeline
from sklearn.svm import LinearSVC

SEED = 42
ROOT = Path(__file__).resolve().parent.parent
DATA_PATH = ROOT / "data" / "raw" / "bbmp-citizen-grievances.csv.gz"
GOLD_PATH = ROOT / "ml" / "eval" / "gold.csv"
MODEL_PATH = ROOT / "ml" / "model.joblib"
META_PATH = ROOT / "ml" / "model.meta.json"

# Quality floors on the gold set (the build fails below any of them).
MIN_GOLD_ROWS = 300
MIN_MACRO_F1 = 0.70
MIN_CLASS_RECALL = 0.50
TARGET_PRECISION = 0.90   # for the confidence threshold chosen from the gold precision/coverage curve
MIN_MARGIN = 0.15         # abstain when top-1 minus top-2 probability is below this
OTHER = "Other"

TOP_8_MAP = {
    "Electrical": "Electrical",
    "Solid Waste (Garbage) Related": "Solid Waste (Garbage) Related",
    "Road Maintenance(Engg)": "Road Maintenance (Engg)",
    "Forest": "Forest & Fallen Trees",
    "veterinary": "Veterinary & Animal Control",
    "Health Dept": "Health Dept & Sanitation",
    "E khata / Khata services": "E-Khata / Khata Services",
    "Road Infrastructure": "Road Maintenance (Engg)",
}

CITIZEN_PHRASES = [
    ("Streetlight not working on main road dark pole fuse", "Electrical"),
    ("Electric pole sparking wire hanging on street", "Electrical"),
    ("Garbage not collected for 3 days overflowing bin", "Solid Waste (Garbage) Related"),
    ("Door to door waste auto skipped our lane", "Solid Waste (Garbage) Related"),
    ("Deep waterlogged pothole on MG Road asphalt damaged", "Road Maintenance (Engg)"),
    ("Road dug up and not tarred causing accidents", "Road Maintenance (Engg)"),
    ("Fallen tree branch blocking footpath and road", "Forest & Fallen Trees"),
    ("Dry dangerous tree needs pruning near transformer", "Forest & Fallen Trees"),
    ("Stray dog menace near primary school biting", "Veterinary & Animal Control"),
    ("Injured stray cattle on main junction", "Veterinary & Animal Control"),
    ("Stagnant drainage water mosquito breeding dengue fogging", "Health Dept & Sanitation"),
    ("Unhygienic public toilet and foul smell", "Health Dept & Sanitation"),
    ("E khata application pending name correction tax", "E-Khata / Khata Services"),
    ("Khata transfer certificate delayed at ward office", "E-Khata / Khata Services"),
]


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def git_sha() -> str:
    try:
        return subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    except Exception:
        return "unknown"


def decide(probs: np.ndarray, classes: np.ndarray, min_conf: float) -> list[str]:
    """Top class, or OTHER when confidence or the top-2 margin is too small."""
    out = []
    for p in probs:
        order = np.argsort(p)[::-1]
        ok = p[order[0]] >= min_conf and (p[order[0]] - p[order[1]]) >= MIN_MARGIN
        out.append(str(classes[order[0]]) if ok else OTHER)
    return out


def ece_brier(probs: np.ndarray, classes: np.ndarray, y: list[str]) -> tuple[float, float]:
    y_arr = np.array(y)
    conf = probs.max(axis=1)
    correct = (classes[probs.argmax(axis=1)] == y_arr).astype(float)
    bins = np.linspace(0, 1, 11)
    ece = 0.0
    for lo, hi in zip(bins[:-1], bins[1:]):
        m = (conf > lo) & (conf <= hi)
        if m.any():
            ece += m.mean() * abs(correct[m].mean() - conf[m].mean())
    onehot = (classes[None, :] == y_arr[:, None]).astype(float)
    return float(ece), float(((probs - onehot) ** 2).sum(axis=1).mean())


def evaluate_gold(model, labels: list[str]) -> tuple[dict, list[str]]:
    gold = pd.read_csv(GOLD_PATH)
    probs = model.predict_proba(gold["text"].tolist())
    classes = model.classes_
    y = gold["label"].tolist()
    in_scope = np.array([lab != OTHER for lab in y])

    # Precision/coverage curve over in-scope predictions; pick the lowest threshold reaching the precision target.
    curve, chosen = [], None
    for t in np.arange(0.30, 0.96, 0.05):
        pred = decide(probs, classes, float(t))
        accepted = [i for i, p in enumerate(pred) if p != OTHER]
        prec = float(np.mean([pred[i] == y[i] for i in accepted])) if accepted else 0.0
        cov = len(accepted) / len(y)
        curve.append({"minConfidence": round(float(t), 2), "precision": round(prec, 3), "coverage": round(cov, 3)})
        if chosen is None and accepted and prec >= TARGET_PRECISION:
            chosen = round(float(t), 2)
    min_conf = chosen if chosen is not None else 0.6
    pred = decide(probs, classes, min_conf)

    all_labels = sorted(set(labels) | {OTHER})
    p, r, f, _ = precision_recall_fscore_support(y, pred, labels=all_labels, zero_division=0)
    ece, brier = ece_brier(probs[in_scope], classes, [lab for lab in y if lab != OTHER])
    cm = confusion_matrix(y, pred, labels=all_labels)

    print(f"\nGOLD ({len(y)} rows) at minConfidence={min_conf}, minMargin={MIN_MARGIN} (abstain -> {OTHER})")
    print(classification_report(y, pred, labels=all_labels, digits=3, zero_division=0))
    print("Confusion matrix (rows=true, cols=pred):", all_labels)
    print(cm)
    print(f"ECE={ece:.3f} Brier={brier:.3f} (in-scope rows)")
    print("Precision/coverage curve:", json.dumps(curve))

    macro_f1 = float(f.mean())
    failures = []
    if len(y) < MIN_GOLD_ROWS:
        failures.append(f"gold set has {len(y)} rows, need >= {MIN_GOLD_ROWS}")
    if chosen is None:
        failures.append(f"no confidence threshold reaches {TARGET_PRECISION:.0%} precision")
    if macro_f1 < MIN_MACRO_F1:
        failures.append(f"gold macro-F1 {macro_f1:.3f} < {MIN_MACRO_F1}")
    for lab, rec in zip(all_labels, r):
        if rec < MIN_CLASS_RECALL:
            failures.append(f"recall for '{lab}' is {rec:.2f} < {MIN_CLASS_RECALL}")
    metrics = {
        "rows": len(y), "macroF1": round(macro_f1, 4), "ece": round(ece, 4), "brier": round(brier, 4),
        "perClass": {lab: {"precision": round(float(pi), 3), "recall": round(float(ri), 3)} for lab, pi, ri in zip(all_labels, p, r)},
        "minConfidence": min_conf, "minMargin": MIN_MARGIN, "curve": curve,
    }
    return metrics, failures


def main() -> int:
    print(f"Loading {DATA_PATH} ...")
    df = pd.read_csv(DATA_PATH, compression="gzip", usecols=["Category", "Sub Category", "Grievance Date"], low_memory=False)
    dates = pd.to_datetime(df["Grievance Date"], errors="coerce")
    df = df.assign(year=dates.dt.year)
    df = df[(df["year"] >= 2020) & (df["year"] <= 2026)].copy()
    df["target"] = df["Category"].astype(str).str.strip().map(TOP_8_MAP)
    df = df[df["target"].notna()].copy()
    df["text"] = df["Sub Category"].fillna("").astype(str).str.strip()
    df = df[df["text"].str.len() > 2].copy()

    phrase_df = pd.DataFrame(CITIZEN_PHRASES, columns=["text", "target"])
    pool = pd.concat([df[df["year"] <= 2024][["text", "target"]], phrase_df]).drop_duplicates()
    pool = pool.drop_duplicates(subset="text", keep="first")
    fit_df = pool
    val_df, test_df = df[df["year"] == 2025], df[df["year"] == 2026]
    print(f"Unique training texts: {len(fit_df):,} | 2025 rows: {len(val_df):,} | 2026 rows: {len(test_df):,}")

    features = FeatureUnion([
        ("word", TfidfVectorizer(ngram_range=(1, 2), sublinear_tf=True, lowercase=True)),
        ("char", TfidfVectorizer(analyzer="char_wb", ngram_range=(2, 5), sublinear_tf=True, lowercase=True)),
    ])
    base = Pipeline([("tfidf", features), ("clf", LinearSVC(random_state=SEED, max_iter=5000, class_weight="balanced"))])
    # Every text is unique, so the 3 internal calibration folds can never share a text with their fit folds.
    model = CalibratedClassifierCV(base, method="sigmoid", cv=3)
    model.fit(fit_df["text"], fit_df["target"])

    for name, part in (("2025", val_df), ("2026", test_df)):
        if len(part):
            print(f"{name} Macro-F1 (secondary, Sub Category text): {f1_score(part['target'], model.predict(part['text']), average='macro'):.4f}")

    probes = [
        ("Streetlight not working on MG Road", "Electrical"),
        ("Garbage not collected for 3 days", "Solid Waste (Garbage) Related"),
        ("Deep waterlogged pothole on road", "Road Maintenance (Engg)"),
        ("Stray dog menace near school", "Veterinary & Animal Control"),
    ]
    passed = sum(model.predict([t])[0] == e for t, e in probes)
    print(f"Sanity probes: {passed}/{len(probes)}")

    gold_metrics, failures = evaluate_gold(model, sorted(fit_df["target"].unique()))
    if passed < len(probes):
        failures.append(f"sanity probes {passed}/{len(probes)}")

    joblib.dump(model, MODEL_PATH)
    model_sha = sha256_file(MODEL_PATH)
    meta = {
        "modelVersion": model_sha[:12],
        "modelSha256": model_sha,
        "trainedAt": datetime.now(timezone.utc).isoformat(),
        "gitSha": git_sha(),
        "seed": SEED,
        "dataSha256": sha256_file(DATA_PATH),
        "goldSha256": sha256_file(GOLD_PATH),
        "splits": {"fitUniqueTexts": len(fit_df), "rows2025": len(val_df), "rows2026": len(test_df)},
        "sklearn": sklearn.__version__, "pandas": pd.__version__, "joblib": joblib.__version__,
        "gold": gold_metrics,
        "gatesPassed": not failures, "gateFailures": failures,
    }
    META_PATH.write_text(json.dumps(meta, indent=2), encoding="utf-8")
    print(f"\nSaved {MODEL_PATH.name} ({MODEL_PATH.stat().st_size:,} bytes) and {META_PATH.name}")
    if failures:
        print("QUALITY GATES FAILED:\n  - " + "\n  - ".join(failures), file=sys.stderr)
        return 2
    print("Quality gates passed.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
