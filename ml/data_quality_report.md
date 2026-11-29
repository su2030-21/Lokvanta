# Lokvanta — BBMP Dataset Quality Report (Phase 2, Milestone 1)

**Source File**: `data/raw/bbmp-citizen-grievances.csv.gz`  
**Shape**: `1,230,890` rows × `12` columns

## 1. Schema, Data Types & Missing Values

| Column | Pandas Dtype | Missing Count | Missing % | Notes |
|---|---|---:|---:|---|
| `Complaint ID` | `int64` | 0 | 0.00% |  |
| `Category` | `str` | 0 | 0.00% |  |
| `Sub Category` | `str` | 0 | 0.00% |  |
| `Grievance Date` | `str` | 0 | 0.00% | 474 invalid/out-of-range dates |
| `Zone Name` | `str` | 587 | 0.05% |  |
| `Ward Name` | `str` | 0 | 0.00% |  |
| `Grievance Mode` | `str` | 587 | 0.05% |  |
| `Grievance Status` | `str` | 57 | 0.00% |  |
| `Staff Remarks` | `str` | 23,036 | 1.87% |  |
| `Staff Name` | `str` | 57 | 0.00% | PII — must drop before training/storage |
| `Staff Designation` | `str` | 587 | 0.05% |  |
| `Rating` | `float64` | 1,190,790 | 96.74% | Too sparse (~97% blank) — do not use as ML target |

## 2. Target Variable (`Category`) Distribution (Top 12)

Total unique categories: **32**

| Category | Count | Share % |
|---|---:|---:|
| Electrical | 429,277 | 34.88% |
| Solid Waste (Garbage) Related | 361,295 | 29.35% |
| Road Maintenance(Engg) | 175,522 | 14.26% |
| Forest | 57,769 | 4.69% |
| veterinary | 51,953 | 4.22% |
| Health Dept | 42,281 | 3.43% |
| E khata / Khata services | 24,992 | 2.03% |
| Road Infrastructure | 20,174 | 1.64% |
| Others | 13,634 | 1.11% |
| Storm  Water Drain(SWD) | 8,589 | 0.70% |
| Revenue Department | 8,435 | 0.69% |
| Town Planning | 6,613 | 0.54% |

## 3. Temporal Coverage (Valid Years 2015–2026)

- **Valid Date Range**: `2020-02-08` to `2026-08-21`
- **Out-of-Range Dates (`<2015` or `>2026`)**: `474`
- **Unparseable Dates**: `0`

| Year | Rows | Suggested Split |
|---|---:|---|
| 2020 | 91,620 | Train (2020-2024) |
| 2021 | 103,504 | Train (2020-2024) |
| 2022 | 118,394 | Train (2020-2024) |
| 2023 | 119,140 | Train (2020-2024) |
| 2024 | 207,016 | Train (2020-2024) |
| 2025 | 342,560 | Validation (2025) |
| 2026 | 248,182 | Test (2026) |

## 4. Identified Data-Quality Issues
1. **PII Column**: `Staff Name` contains staff personal names and must be dropped.
2. **Invalid Dates**: `474` rows have impossible years (`<2015` or `>2026`) and `0` are unparseable.
3. **Extreme Sparsity in `Rating`**: `96.74%` missing; polarized where present — exclude as ML target.
4. **Duplicate `Complaint ID`s**: `0` duplicate IDs detected.
5. **Class Imbalance & Casing**: Top 4 categories cover >80% of rows; minor casing inconsistency (e.g., `veterinary` lowercase).
6. **No Citizen Free Text**: Dataset has `Category`, `Sub Category`, and `Staff Remarks`, so Milestone 2 should combine text fields + curated citizen phrases or Kaggle GoI text.

## 5. Recommended Next Step
Proceed to **Phase 2, Milestone 2 (`ml/train.py`)**: clean PII and invalid dates, apply temporal split (`2020–2024` train / `2025` val / `2026` test), and train the baseline `TF-IDF + LinearSVC` classifier.
