"""Unit and integrity tests for Milestone 2 automatic image captioning."""

import json
from pathlib import Path

from pipeline.generate_captions import clean_caption, apply_captions_to_metadata


def test_clean_caption_normalizes_whitespace_and_capitalization():
    assert clean_caption("  a   red cat sitting on grass  ") == "A red cat sitting on grass."
    assert clean_caption("mountain lake at sunset.") == "Mountain lake at sunset."
    assert clean_caption("") == ""


def test_apply_captions_to_metadata_records_model_provenance(tmp_path: Path):
    meta_path = tmp_path / "metadata.json"
    meta_path.write_text(
        json.dumps(
            {
                "version": "1.0.0",
                "count": 2,
                "images": [
                    {"id": "img_001", "filename": "a.webp", "caption": ""},
                    {"id": "img_002", "filename": "b.webp", "caption": ""},
                ],
            }
        ),
        encoding="utf-8",
    )
    model_info = {
        "checkpoint": "Salesforce/blip-image-captioning-base",
        "revision": "abc123",
        "license": "BSD-3-Clause",
        "device": "cpu",
        "avg_latency_ms": 420.5,
    }
    updated = apply_captions_to_metadata(
        meta_path,
        {"img_001": "a scenic lake", "img_002": "a tabby cat."},
        model_info,
    )
    assert updated["caption_model"]["checkpoint"] == "Salesforce/blip-image-captioning-base"
    assert updated["caption_model"]["license"] == "BSD-3-Clause"
    assert updated["images"][0]["caption"] == "A scenic lake."
    assert updated["images"][1]["caption"] == "A tabby cat."


def test_all_60_dataset_images_have_non_empty_captions_and_provenance():
    repo_root = Path(__file__).resolve().parent.parent.parent
    data = json.loads((repo_root / "dataset" / "metadata.json").read_text(encoding="utf-8"))
    assert "caption_model" in data
    assert data["caption_model"]["checkpoint"] == "Salesforce/blip-image-captioning-base"
    assert data["caption_model"]["license"] == "BSD-3-Clause"
    assert len(data["images"]) == 100
    for item in data["images"]:
        assert isinstance(item.get("caption"), str) and len(item["caption"].strip()) >= 8, (
            f"Missing or too-short caption for {item['id']}"
        )

