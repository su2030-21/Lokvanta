# Lokvanta — Collected Datasets Manifest

> **Location**: `data/raw/`  
> **Collection Date**: 2026-11-28  
> **Compliance**: Staff names stripped from `bbmp_grievances_sample.csv` (`Staff Designation` reduced to role only, e.g. JE/AE; numbers/emails redacted in Staff Remarks); other raw files are gitignored, regenerate with `ml/collect_datasets.py`; live APIs fetched cleanly without auth/CAPTCHA bypass.

| File | Source | Type | Rows | Usage in Lokvanta |
|---|---|---|---|---|
| `nyc_311_live.csv` | NYC Open Data Socrata API (`erm2-nwe9.json`) | **Real-Time Live Stream** | 1,000 | Live civic grievance feed on `/analytics` + Open311 benchmarking |
| `cfpb_consumer_live.csv` | CFPB Consumer Complaint API (`search/api/v1/`) | **Real-Time Live Stream** | 500 | Consumer forum / E-consumer grievance reference (`consumerhelpline.gov.in` analog) |
| `india_open_meteo_live.csv` | Open-Meteo Forecast & Air Quality API | **Real-Time Live Stream** | 8 Indian cities | Live weather & US AQI environmental risk badges |
| `bbmp-citizen-grievances.csv.gz` | GitHub `Vonter/bbmp-citizen-grievances` (ODbL-1.0) | **Historical Indian Civic Benchmark** | ~1.23M (28.8 MB) | Phase 4 `open_data` ETL & category/SLA ML training |
| `bbmp_grievances_sample.csv` | Derived from `bbmp-citizen-grievances.csv.gz` | **Clean Sample (PII stripped)** | 2,000 | Fast local inspection & seed/reference testing |

## Refresh Commands
- Re-fetch live streams anytime: `python ml/collect_datasets.py`
- Scrape additional public non-gated HTML tables: `python ml/scrape_public_data.py --url "<PUBLIC_URL>" --out "data/raw/scraped.csv"`
