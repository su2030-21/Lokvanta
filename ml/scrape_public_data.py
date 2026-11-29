"""
Compliant Public Civic Data Scraper (BeautifulSoup) for Lokvanta.

Extracts structured HTML tables or list items from public, non-gated
government/municipal pages (e.g. ward directories, department contacts,
public SLA tables) while respecting robots.txt and polite rate limits.

Usage:
    python ml/scrape_public_data.py --url <PUBLIC_URL> --out data/raw/scraped_table.csv
"""

from __future__ import annotations

import argparse
import csv
import sys
import time
from pathlib import Path
from urllib.parse import urlparse
from urllib.robotparser import RobotFileParser

import requests
from bs4 import BeautifulSoup

USER_AGENT = "LokvantaCivicDataBot/1.0 (+https://github.com/lokvanta; educational-research)"
REQUEST_TIMEOUT_SEC = 15
POLITE_DELAY_SEC = 1.5


def is_allowed_by_robots(url: str, user_agent: str = USER_AGENT) -> bool:
    """Check robots.txt before fetching a public URL."""
    parsed = urlparse(url)
    robots_url = f"{parsed.scheme}://{parsed.netloc}/robots.txt"
    rp = RobotFileParser()
    try:
        resp = requests.get(
            robots_url,
            headers={"User-Agent": user_agent},
            timeout=REQUEST_TIMEOUT_SEC,
        )
        if resp.status_code == 200:
            rp.parse(resp.text.splitlines())
            return rp.can_fetch(user_agent, url)
        # If no robots.txt exists (404), standard convention allows public GETs
        return resp.status_code == 404
    except requests.RequestException:
        return False


def fetch_html(url: str) -> str:
    """Fetch public HTML with timeout and polite delay; never bypasses auth or CAPTCHA."""
    time.sleep(POLITE_DELAY_SEC)
    resp = requests.get(
        url,
        headers={"User-Agent": user_agent_header()},
        timeout=REQUEST_TIMEOUT_SEC,
    )
    resp.raise_for_status()
    return resp.text


def user_agent_header() -> str:
    return USER_AGENT


def extract_first_table(html: str, table_selector: str = "table") -> tuple[list[str], list[list[str]]]:
    """Parse the first matching HTML table into (headers, rows) using BeautifulSoup."""
    soup = BeautifulSoup(html, "html.parser")
    table = soup.select_one(table_selector)
    if table is None:
        return [], []

    headers: list[str] = []
    header_row = table.find("thead")
    if header_row:
        headers = [th.get_text(" ", strip=True) for th in header_row.find_all(["th", "td"])]

    rows: list[list[str]] = []
    body = table.find("tbody") or table
    for tr in body.find_all("tr"):
        cells = [td.get_text(" ", strip=True) for td in tr.find_all(["td", "th"])]
        if not cells:
            continue
        if not headers and tr.find_all("th"):
            headers = cells
            continue
        rows.append(cells)

    if not headers and rows:
        headers = [f"col_{i + 1}" for i in range(len(rows[0]))]

    return headers, rows


def write_csv(out_path: Path, headers: list[str], rows: list[list[str]]) -> None:
    """Write extracted rows to UTF-8 CSV."""
    out_path.parent.mkdir(parents=True, exist_ok=True)
    with out_path.open("w", newline="", encoding="utf-8") as f:
        writer = csv.writer(f)
        if headers:
            writer.writerow(headers)
        writer.writerows(rows)


def main() -> int:
    parser = argparse.ArgumentParser(description="Lokvanta compliant BeautifulSoup public table scraper")
    parser.add_argument("--url", required=True, help="Public non-gated HTTP/HTTPS URL to scrape")
    parser.add_argument("--selector", default="table", help="CSS selector for target table (default: table)")
    parser.add_argument("--out", default="data/raw/scraped_public_data.csv", help="Output CSV path")
    args = parser.parse_args()

    parsed = urlparse(args.url)
    if parsed.scheme not in {"http", "https"}:
        print("Error: Only http/https URLs are supported.", file=sys.stderr)
        return 1

    if not is_allowed_by_robots(args.url):
        print(f"Blocked by robots.txt or unreachable: {args.url}", file=sys.stderr)
        return 2

    html = fetch_html(args.url)
    headers, rows = extract_first_table(html, args.selector)
    if not rows:
        print(f"No rows found for selector '{args.selector}' at {args.url}", file=sys.stderr)
        return 3

    out_path = Path(args.out)
    write_csv(out_path, headers, rows)
    print(f"Saved {len(rows)} rows to {out_path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
