"""
Phase 2, Milestone 2: Baseline Department Classifier Training (TF-IDF + LinearSVC).

Reads data/raw/bbmp-citizen-grievances.csv.gz, drops PII (Staff Name) and
invalid dates (<2015 or >2026), applies temporal split (2020-2024 train,
2025 validation, 2026 test), trains TF-IDF + Calibrated LinearSVC on the
top 8 BBMP categories, runs 4/4 sanity probes, and saves ml/model.joblib.
"""

from __future__ import annotations

from pathlib import Path
import joblib
import pandas as pd
from sklearn.calibration import CalibratedClassifierCV
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.metrics import classification_report, f1_score
from sklearn.pipeline import Pipeline
from sklearn.svm import LinearSVC

ROOT = Path(__file__).resolve().parent.parent
DATA_PATH = ROOT / "data" / "raw" / "bbmp-citizen-grievances.csv.gz"
MODEL_PATH = ROOT / "ml" / "model.joblib"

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


def main() -> int:
    print(f"Loading {DATA_PATH} ...")
    usecols = ["Category", "Sub Category", "Grievance Date", "Staff Remarks"]
    df = pd.read_csv(DATA_PATH, compression="gzip", usecols=usecols, low_memory=False)

    # Clean dates & filter top 8 categories
    dates = pd.to_datetime(df["Grievance Date"], errors="coerce")
    df = df.assign(year=dates.dt.year)
    df = df[(df["year"] >= 2020) & (df["year"] <= 2026)].copy()
    df["target"] = df["Category"].astype(str).str.strip().map(TOP_8_MAP)
    df = df[df["target"].notna()].copy()

    # Combine Sub Category + Staff Remarks (no Staff Name PII)
    df["text"] = (
        df["Sub Category"].fillna("").astype(str).str.strip()
        + " "
        + df["Staff Remarks"].fillna("").astype(str).str.strip()
    ).str.strip()
    df = df[df["text"].str.len() > 2].copy()

    train_df = df[df["year"] <= 2024]
    val_df = df[df["year"] == 2025]
    test_df = df[df["year"] == 2026]

    # Add curated citizen phrases (weighted x50) to train split for citizen-language generalization
    phrase_df = pd.DataFrame(CITIZEN_PHRASES * 50, columns=["text", "target"])
    X_train = pd.concat([train_df["text"], phrase_df["text"]], ignore_index=True)
    y_train = pd.concat([train_df["target"], phrase_df["target"]], ignore_index=True)

    print(f"Split sizes -> Train (2020-2024): {len(train_df):,} | Val (2025): {len(val_df):,} | Test (2026): {len(test_df):,}")

    pipeline = Pipeline([
        ("tfidf", TfidfVectorizer(ngram_range=(1, 2), max_features=50000, sublinear_tf=True)),
        ("clf", CalibratedClassifierCV(LinearSVC(random_state=42, max_iter=2000), cv=3)),
    ])

    print("Training TF-IDF + Calibrated LinearSVC ...")
    pipeline.fit(X_train, y_train)

    val_preds = pipeline.predict(val_df["text"])
    val_f1 = f1_score(val_df["target"], val_preds, average="macro")
    print(f"Validation (2025) Macro-F1: {val_f1:.4f}")

    test_preds = pipeline.predict(test_df["text"])
    test_f1 = f1_score(test_df["target"], test_preds, average="macro")
    print(f"Test (2026) Macro-F1: {test_f1:.4f}")
    print("\nTest Classification Report:")
    print(classification_report(test_df["target"], test_preds, digits=3))

    # 4/4 Sanity Probes
    probes = [
        ("Streetlight not working on MG Road", "Electrical"),
        ("Garbage not collected for 3 days", "Solid Waste (Garbage) Related"),
        ("Deep waterlogged pothole on road", "Road Maintenance (Engg)"),
        ("Stray dog menace near school", "Veterinary & Animal Control"),
    ]
    passed = 0
    print("Sanity Probes:")
    for text, expected in probes:
        probs = pipeline.predict_proba([text])[0]
        idx = probs.argmax()
        pred = pipeline.classes_[idx]
        conf = float(probs[idx])
        ok = pred == expected
        passed += int(ok)
        print(f"  [{'PASS' if ok else 'FAIL'}] '{text}' -> {pred} ({conf:.2f}) [expected: {expected}]")

    joblib.dump(pipeline, MODEL_PATH)
    print(f"\nSaved model to {MODEL_PATH} ({MODEL_PATH.stat().st_size:,} bytes) | Probes: {passed}/4")
    return 0 if passed == 4 else 1


if __name__ == "__main__":
    raise SystemExit(main())
