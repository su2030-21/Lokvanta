"""
Structured Dataset Collector for Lokvanta.

Fetches real-time and open-source civic/consumer grievance datasets into data/raw/:
1. NYC 311 Service Requests (Live Socrata Open Data API - latest 1,000 records)
2. CFPB Consumer Complaints (Live Consumer Finance API - latest 500 records)
3. Open-Meteo Live Weather & Air Quality (8 Indian cities)
4. BBMP Citizen Grievances (GitHub Vonter/bbmp-citizen-grievances - ODbL-1.0)
"""

from __future__ import annotations

import csv
import gzip
import json
import shutil
import urllib.parse
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RAW_DIR = ROOT / "data" / "raw"
USER_AGENT = "LokvantaDatasetCollector/1.0 (+https://github.com/lokvanta)"


def fetch_json(url: str, timeout: int = 30) -> object:
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT, "Accept": "application/json"})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8"))


def collect_nyc_311(limit: int = 1000) -> int:
    url = (
        "https://data.cityofnewyork.us/resource/erm2-nwe9.json"
        f"?$limit={limit}&$order=created_date%20DESC"
    )
    records = fetch_json(url)
    fields = [
        "unique_key",
        "created_date",
        "closed_date",
        "agency",
        "agency_name",
        "complaint_type",
        "descriptor",
        "location_type",
        "incident_zip",
        "incident_address",
        "city",
        "borough",
        "status",
        "resolution_description",
        "latitude",
        "longitude",
    ]
    out_path = RAW_DIR / "nyc_311_live.csv"
    with out_path.open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=fields, extrasaction="ignore")
        writer.writeheader()
        for row in records:
            writer.writerow({k: row.get(k, "") for k in fields})
    return len(records)


def collect_cfpb(size: int = 500) -> int:
    url = (
        "https://www.consumerfinance.gov/data-research/consumer-complaints/search/api/v1/"
        f"?size={size}&sort=created_date_desc"
    )
    payload = fetch_json(url)
    hits = payload.get("hits", {}).get("hits", [])
    fields = [
        "complaint_id",
        "date_received",
        "product",
        "sub_product",
        "issue",
        "sub_issue",
        "company",
        "state",
        "zip_code",
        "submitted_via",
        "company_response",
        "timely",
        "consumer_disputed",
    ]
    out_path = RAW_DIR / "cfpb_consumer_live.csv"
    with out_path.open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=fields, extrasaction="ignore")
        writer.writeheader()
        for item in hits:
            src = item.get("_source", {})
            writer.writerow({k: src.get(k, "") for k in fields})
    return len(hits)


def collect_open_meteo_india() -> int:
    cities = [
        ("Bengaluru", 12.9716, 77.5946),
        ("Delhi", 28.6139, 77.2090),
        ("Mumbai", 19.0760, 72.8777),
        ("Chennai", 13.0827, 80.2707),
        ("Hyderabad", 17.3850, 78.4867),
        ("Kolkata", 22.5726, 88.3639),
        ("Pune", 18.5204, 73.8567),
        ("Ahmedabad", 23.0225, 72.5714),
    ]
    rows = []
    fetched_at = datetime.now(timezone.utc).isoformat()
    for name, lat, lon in cities:
        w_url = (
            f"https://api.open-meteo.com/v1/forecast?latitude={lat}&longitude={lon}"
            "&current=temperature_2m,relative_humidity_2m,precipitation,wind_speed_10m"
        )
        a_url = (
            f"https://air-quality-api.open-meteo.com/v1/air-quality?latitude={lat}&longitude={lon}"
            "&current=pm10,pm2_5,us_aqi"
        )
        w = fetch_json(w_url).get("current", {})
        a = fetch_json(a_url).get("current", {})
        rows.append(
            {
                "city": name,
                "latitude": lat,
                "longitude": lon,
                "temperature_c": w.get("temperature_2m", ""),
                "humidity_pct": w.get("relative_humidity_2m", ""),
                "precipitation_mm": w.get("precipitation", ""),
                "wind_speed_kmh": w.get("wind_speed_10m", ""),
                "pm10": a.get("pm10", ""),
                "pm2_5": a.get("pm2_5", ""),
                "us_aqi": a.get("us_aqi", ""),
                "fetched_at_utc": fetched_at,
            }
        )
    out_path = RAW_DIR / "india_open_meteo_live.csv"
    fields = list(rows[0].keys())
    with out_path.open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=fields)
        writer.writeheader()
        writer.writerows(rows)
    return len(rows)


def collect_bbmp_grievances() -> tuple[int, Path]:
    url = "https://raw.githubusercontent.com/Vonter/bbmp-citizen-grievances/main/data/citizen-grievances.csv.gz"
    gz_path = RAW_DIR / "bbmp-citizen-grievances.csv.gz"
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(req, timeout=120) as resp, gz_path.open("wb") as out:
        shutil.copyfileobj(resp, out)

    # Count rows and also write a clean 2,000-row sample CSV (dropping Staff Name PII)
    sample_path = RAW_DIR / "bbmp_grievances_sample.csv"
    total_rows = 0
    with gzip.open(gz_path, "rt", encoding="utf-8", errors="replace") as gz_in, sample_path.open(
        "w", newline="", encoding="utf-8"
    ) as sample_out:
        reader = csv.DictReader(gz_in)
        keep_cols = [c for c in (reader.fieldnames or []) if c.lower() not in {"staff name", "staff_name"}]
        writer = csv.DictWriter(sample_out, fieldnames=keep_cols, extrasaction="ignore")
        writer.writeheader()
        for row in reader:
            total_rows += 1
            if total_rows <= 2000:
                writer.writerow({k: row.get(k, "") for k in keep_cols})
    return total_rows, gz_path


def main() -> int:
    RAW_DIR.mkdir(parents=True, exist_ok=True)
    results = {}

    try:
        results["nyc_311_live.csv"] = f"{collect_nyc_311()} rows"
    except Exception as exc:
        results["nyc_311_live.csv"] = f"ERROR: {exc}"

    try:
        results["cfpb_consumer_live.csv"] = f"{collect_cfpb()} rows"
    except Exception as exc:
        results["cfpb_consumer_live.csv"] = f"ERROR: {exc}"

    try:
        results["india_open_meteo_live.csv"] = f"{collect_open_meteo_india()} rows"
    except Exception as exc:
        results["india_open_meteo_live.csv"] = f"ERROR: {exc}"

    try:
        bbmp_count, gz_path = collect_bbmp_grievances()
        results["bbmp-citizen-grievances.csv.gz"] = f"{bbmp_count} total rows ({gz_path.stat().st_size:,} bytes) + 2,000-row sample"
    except Exception as exc:
        results["bbmp-citizen-grievances.csv.gz"] = f"ERROR: {exc}"

    for name, status in results.items():
        print(f"{name}: {status}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
