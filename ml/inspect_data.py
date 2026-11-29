"""
Milestone 1: BBMP Citizen Grievances Data Inspection & Quality Report.

Reads data/raw/bbmp-citizen-grievances.csv.gz, profiles rows, columns,
data types, missing values, target (Category) distribution, date validity,
and writes ml/data_quality_report.md. Does NOT train any model.
"""

from __future__ import annotations

from pathlib import Path
import pandas as pd

ROOT = Path(__file__).resolve().parent.parent
DATA_PATH = ROOT / "data" / "raw" / "bbmp-citizen-grievances.csv.gz"
REPORT_PATH = ROOT / "ml" / "data_quality_report.md"


def main() -> int:
    if not DATA_PATH.exists():
        raise FileNotFoundError(f"Dataset not found: {DATA_PATH}")

    df = pd.read_csv(DATA_PATH, compression="gzip", low_memory=False)
    n_rows, n_cols = df.shape

    # Missing values & dtypes
    null_counts = df.isna().sum()
    null_pct = (null_counts / n_rows * 100).round(2)

    # Date parsing & invalid date detection
    parsed_dates = pd.to_datetime(df["Grievance Date"], errors="coerce")
    unparseable_dates = int(parsed_dates.isna().sum())
    valid_window = (parsed_dates.dt.year >= 2015) & (parsed_dates.dt.year <= 2026)
    out_of_range_dates = int((~valid_window & parsed_dates.notna()).sum())
    valid_dates = parsed_dates[valid_window]
    min_date = valid_dates.min().strftime("%Y-%m-%d")
    max_date = valid_dates.max().strftime("%Y-%m-%d")

    year_counts = valid_dates.dt.year.value_counts().sort_index()

    # Duplicate Complaint IDs
    dup_ids = int(df["Complaint ID"].duplicated().sum())

    # Target variable (Category) distribution
    cat_counts = df["Category"].fillna("<MISSING>").astype(str).str.strip().value_counts()
    top_cats = cat_counts.head(12)

    # Print summary to console
    print(f"Rows: {n_rows:,} | Columns: {n_cols}")
    print("\nColumn Dtypes & Missing Values:")
    for col in df.columns:
        print(f"  - {col}: dtype={df[col].dtype}, missing={null_counts[col]:,} ({null_pct[col]}%)")
    print(f"\nDate Range (2015-2026 valid): {min_date} to {max_date}")
    print(f"Unparseable dates: {unparseable_dates:,} | Out-of-range dates (<2015 or >2026): {out_of_range_dates:,}")
    print(f"Duplicate Complaint IDs: {dup_ids:,}")
    print(f"\nUnique Categories: {cat_counts.shape[0]}")
    print("Top 10 Categories:")
    for cat, cnt in cat_counts.head(10).items():
        print(f"  - {cat}: {cnt:,} ({cnt / n_rows * 100:.2f}%)")

    # Build Markdown report
    lines = [
        "# Lokvanta — BBMP Dataset Quality Report (Phase 2, Milestone 1)",
        "",
        f"**Source File**: `data/raw/bbmp-citizen-grievances.csv.gz`  ",
        f"**Shape**: `{n_rows:,}` rows × `{n_cols}` columns",
        "",
        "## 1. Schema, Data Types & Missing Values",
        "",
        "| Column | Pandas Dtype | Missing Count | Missing % | Notes |",
        "|---|---|---:|---:|---|",
    ]
    for col in df.columns:
        note = ""
        if col == "Staff Name":
            note = "PII — must drop before training/storage"
        elif col == "Rating":
            note = "Too sparse (~97% blank) — do not use as ML target"
        elif col == "Grievance Date":
            note = f"{out_of_range_dates + unparseable_dates} invalid/out-of-range dates"
        lines.append(f"| `{col}` | `{df[col].dtype}` | {null_counts[col]:,} | {null_pct[col]:.2f}% | {note} |")

    lines.extend(
        [
            "",
            "## 2. Target Variable (`Category`) Distribution (Top 12)",
            "",
            f"Total unique categories: **{cat_counts.shape[0]}**",
            "",
            "| Category | Count | Share % |",
            "|---|---:|---:|",
        ]
    )
    for cat, cnt in top_cats.items():
        lines.append(f"| {cat} | {cnt:,} | {cnt / n_rows * 100:.2f}% |")

    lines.extend(
        [
            "",
            "## 3. Temporal Coverage (Valid Years 2015–2026)",
            "",
            f"- **Valid Date Range**: `{min_date}` to `{max_date}`",
            f"- **Out-of-Range Dates (`<2015` or `>2026`)**: `{out_of_range_dates:,}`",
            f"- **Unparseable Dates**: `{unparseable_dates:,}`",
            "",
            "| Year | Rows | Suggested Split |",
            "|---|---:|---|",
        ]
    )
    for yr, cnt in year_counts.items():
        split = "Train (2020-2024)" if 2020 <= yr <= 2024 else ("Validation (2025)" if yr == 2025 else ("Test (2026)" if yr == 2026 else "Exclude (<2020)"))
        lines.append(f"| {yr} | {cnt:,} | {split} |")

    lines.extend(
        [
            "",
            "## 4. Identified Data-Quality Issues",
            f"1. **PII Column**: `Staff Name` contains staff personal names and must be dropped.",
            f"2. **Invalid Dates**: `{out_of_range_dates:,}` rows have impossible years (`<2015` or `>2026`) and `{unparseable_dates:,}` are unparseable.",
            f"3. **Extreme Sparsity in `Rating`**: `{null_pct['Rating']:.2f}%` missing; polarized where present — exclude as ML target.",
            f"4. **Duplicate `Complaint ID`s**: `{dup_ids:,}` duplicate IDs detected.",
            "5. **Class Imbalance & Casing**: Top 4 categories cover >80% of rows; minor casing inconsistency (e.g., `veterinary` lowercase).",
            "6. **No Citizen Free Text**: Dataset has `Category`, `Sub Category`, and `Staff Remarks`, so Milestone 2 should combine text fields + curated citizen phrases or Kaggle GoI text.",
            "",
            "## 5. Recommended Next Step",
            "Proceed to **Phase 2, Milestone 2 (`ml/train.py`)**: clean PII and invalid dates, apply temporal split (`2020–2024` train / `2025` val / `2026` test), and train the baseline `TF-IDF + LinearSVC` classifier.",
        ]
    )

    REPORT_PATH.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"\nReport written to: {REPORT_PATH}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
