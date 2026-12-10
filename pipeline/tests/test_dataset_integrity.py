"""Integration test verifying Milestone 1 dataset integrity and licensing compliance."""

import json
from collections import Counter
from pathlib import Path
from PIL import Image

from pipeline.licensing import is_allowed_license

REPO_ROOT = Path(__file__).resolve().parent.parent.parent
METADATA_PATH = REPO_ROOT / "dataset" / "metadata.json"
IMAGES_DIR = REPO_ROOT / "dataset" / "images"
SOURCES_MD = REPO_ROOT / "SOURCES.md"

REQUIRED_PROVENANCE_FIELDS = (
    "id",
    "filename",
    "category",
    "source_platform",
    "original_url",
    "author",
    "license",
    "attribution_text",
    "retrieved_at",
    "modifications",
)


def test_dataset_has_at_least_60_balanced_licensed_images():
    assert METADATA_PATH.exists(), "dataset/metadata.json missing"
    assert SOURCES_MD.exists(), "SOURCES.md missing"

    data = json.loads(METADATA_PATH.read_text(encoding="utf-8"))
    images = data["images"]
    assert len(images) == 100, f"Expected 100 images, found {len(images)}"

    counts = Counter(item["category"] for item in images)
    assert len(counts) >= 6, f"Expected >=6 dynamic categories, found {dict(counts)}"
    for item in images:
        assert isinstance(item.get("categories"), list) and len(item["categories"]) >= 1

    sources_text = SOURCES_MD.read_text(encoding="utf-8")
    seen_ids = set()
    for item in images:
        assert item["id"] not in seen_ids, f"Duplicate id: {item['id']}"
        seen_ids.add(item["id"])

        for field in REQUIRED_PROVENANCE_FIELDS:
            assert item.get(field), f"{item['id']} missing field '{field}'"

        assert is_allowed_license(item["license"]), f"Disallowed license: {item['license']}"
        assert item["modified"] is True
        assert item["id"] in sources_text and item["filename"] in sources_text

        img_path = IMAGES_DIR / item["filename"]
        assert img_path.exists(), f"Missing image file: {img_path}"
        with Image.open(img_path) as img:
            assert img.format == "WEBP"
            assert max(img.size) <= 1280
            assert img.size == (item["width"], item["height"])
