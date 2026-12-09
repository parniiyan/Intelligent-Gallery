"""Automated open-license dataset fetcher using the Wikimedia Commons API."""

from __future__ import annotations

import datetime as dt
import json
import time
from pathlib import Path
from typing import Any
import requests

from pipeline.licensing import attribution_required, is_allowed_license, strip_html
from pipeline.preprocess import preprocess_dataset

API_URL = "https://commons.wikimedia.org/w/api.php"
USER_AGENT = "IntelligentGalleryAcademicProject/1.0 (https://github.com/parniiyan/Intelligent-Gallery; parniyanarif@gmail.com)"

# 6 distinct categories x 10 images = 60 curated images
CATEGORY_QUERIES: dict[str, list[str]] = {
    "nature": [
        "mountain lake landscape photography",
        "autumn forest trees photography",
        "waterfall nature river photography",
        "desert sand dunes sunset",
        "ocean beach waves sunset",
    ],
    "animals": [
        "domestic cat portrait photography",
        "dog running grass photography",
        "wild lion safari photography",
        "colorful bird perched branch",
        "horse meadow photography",
    ],
    "architecture": [
        "historic mosque dome architecture",
        "suspension bridge cityscape",
        "modern skyscraper city skyline",
        "medieval stone castle architecture",
        "european old town street",
    ],
    "food": [
        "fresh pizza table photography",
        "colorful fresh fruit market",
        "coffee cup latte cafe",
        "artisan bread bakery loaf",
        "chocolate cake dessert plate",
    ],
    "sports": [
        "football soccer match players",
        "road cycling race cyclist",
        "mountain hiking trail hiker",
        "alpine skiing snow skier",
        "tennis player court match",
    ],
    "art": [
        "ceramic pottery handmade vase",
        "oil painting canvas artwork",
        "marble sculpture museum statue",
        "acoustic guitar musical instrument",
        "persian carpet textile pattern",
    ],
}

IMAGES_PER_CATEGORY = 10


def _search_commons(session: requests.Session, query: str, limit: int = 20) -> list[dict[str, Any]]:
    params = {
        "action": "query",
        "format": "json",
        "generator": "search",
        "gsrnamespace": "6",
        "gsrsearch": f"filetype:bitmap {query}",
        "gsrlimit": str(limit),
        "prop": "imageinfo",
        "iiprop": "url|size|mime|extmetadata",
        "iiurlwidth": "1280",
    }
    resp = session.get(API_URL, params=params, timeout=20)
    resp.raise_for_status()
    pages = resp.json().get("query", {}).get("pages", {})
    return list(pages.values())


def _extract_candidate(page: dict[str, Any]) -> dict[str, Any] | None:
    infos = page.get("imageinfo") or []
    if not infos:
        return None
    info = infos[0]
    mime = info.get("mime", "")
    if mime not in {"image/jpeg", "image/png"}:
        return None

    width = int(info.get("width") or 0)
    height = int(info.get("height") or 0)
    if width < 640 or height < 480:
        return None
    ratio = width / float(height)
    if ratio < 0.55 or ratio > 2.1:
        return None

    meta = info.get("extmetadata") or {}
    lic_short = strip_html((meta.get("LicenseShortName") or {}).get("value", ""))
    if not is_allowed_license(lic_short):
        return None

    author = strip_html((meta.get("Artist") or {}).get("value", ""))
    if not author or len(author) > 120:
        return None

    desc_url = info.get("descriptionurl", "")
    download_url = info.get("thumburl") or info.get("url", "")
    if not desc_url or not download_url:
        return None

    lic_url = strip_html((meta.get("LicenseUrl") or {}).get("value", ""))
    return {
        "title": page.get("title", ""),
        "original_url": desc_url,
        "download_url": download_url,
        "author": author,
        "license": lic_short,
        "license_url": lic_url,
        "attribution_required": attribution_required(lic_short),
        "attribution_text": f"{author}, {lic_short}, via Wikimedia Commons",
        "mime": mime,
    }


def fetch_dataset(repo_root: Path) -> list[dict[str, Any]]:
    raw_dir = repo_root / "dataset" / "raw"
    raw_dir.mkdir(parents=True, exist_ok=True)
    today = dt.date.today().isoformat()

    session = requests.Session()
    session.headers.update({"User-Agent": USER_AGENT})

    seen_urls: set[str] = set()
    manifest: list[dict[str, Any]] = []
    global_idx = 1

    for category, queries in CATEGORY_QUERIES.items():
        collected = 0
        per_query_target = max(1, IMAGES_PER_CATEGORY // len(queries))
        for q_idx, query in enumerate(queries):
            if collected >= IMAGES_PER_CATEGORY:
                break
            # Spread evenly across sub-queries (e.g. 2 per sub-query); last query fills any remainder
            remaining_queries = len(queries) - q_idx
            quota = (
                IMAGES_PER_CATEGORY - collected
                if remaining_queries == 1
                else min(per_query_target, IMAGES_PER_CATEGORY - collected)
            )
            taken_here = 0
            pages = _search_commons(session, query, limit=18)
            for page in pages:
                if taken_here >= quota or collected >= IMAGES_PER_CATEGORY:
                    break
                cand = _extract_candidate(page)
                if not cand or cand["original_url"] in seen_urls:
                    continue

                ext = ".png" if cand["mime"] == "image/png" else ".jpg"
                raw_filename = f"{category}_{collected + 1:02d}{ext}"
                raw_path = raw_dir / raw_filename

                try:
                    img_resp = session.get(cand["download_url"], timeout=25)
                    img_resp.raise_for_status()
                    if len(img_resp.content) < 15_000:
                        continue
                    raw_path.write_bytes(img_resp.content)
                except Exception as exc:
                    print(f"Skipping {cand['title']}: {exc}")
                    continue

                seen_urls.add(cand["original_url"])
                collected += 1
                taken_here += 1
                manifest.append(
                    {
                        "id": f"img_{global_idx:03d}",
                        "filename": f"{category}_{collected:02d}.webp",
                        "raw_filename": raw_filename,
                        "category": category,
                        "subtopic": query,
                        "source_platform": "Wikimedia Commons",
                        "original_url": cand["original_url"],
                        "author": cand["author"],
                        "license": cand["license"],
                        "license_url": cand["license_url"],
                        "attribution_required": cand["attribution_required"],
                        "attribution_text": cand["attribution_text"],
                        "retrieved_at": today,
                    }
                )
                global_idx += 1
                time.sleep(0.15)

        print(f"Category '{category}': collected {collected}/{IMAGES_PER_CATEGORY}")
        if collected < IMAGES_PER_CATEGORY:
            raise RuntimeError(f"Only collected {collected}/{IMAGES_PER_CATEGORY} images for {category}")

    manifest_path = raw_dir / "manifest.json"
    manifest_path.write_text(json.dumps(manifest, indent=2, ensure_ascii=False), encoding="utf-8")

    return preprocess_dataset(
        raw_manifest_path=manifest_path,
        out_images_dir=repo_root / "dataset" / "images",
        out_metadata_path=repo_root / "dataset" / "metadata.json",
        sources_md_path=repo_root / "SOURCES.md",
        max_edge=1024,
        quality=80,
    )


if __name__ == "__main__":
    root = Path(__file__).resolve().parent.parent
    records = fetch_dataset(root)
    print(f"Successfully fetched and preprocessed {len(records)} images.")
