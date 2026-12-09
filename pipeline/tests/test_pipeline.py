"""Unit tests for Milestone 1 dataset sourcing, licensing, and preprocessing."""

from pathlib import Path
from PIL import Image

from pipeline.licensing import is_allowed_license, strip_html, render_sources_markdown
from pipeline.preprocess import extract_dominant_color, convert_to_webp


def test_license_whitelist_accepts_open_redistribution_licenses():
    for lic in [
        "CC0",
        "Public domain",
        "CC BY 2.0",
        "CC BY 3.0",
        "CC BY 4.0",
        "CC BY-SA 3.0",
        "CC BY-SA 4.0",
    ]:
        assert is_allowed_license(lic), f"Expected allowed: {lic}"


def test_license_whitelist_rejects_restricted_or_unclear_licenses():
    for lic in ["", "All rights reserved", "CC BY-NC 4.0", "CC BY-ND 4.0", "Fair use", "Unknown"]:
        assert not is_allowed_license(lic), f"Expected rejected: {lic}"


def test_strip_html_cleans_wikimedia_artist_markup():
    raw = '<a href="//commons.wikimedia.org/wiki/User:Jane" title="User:Jane">Jane Doe</a> &amp; Co.'
    assert strip_html(raw) == "Jane Doe & Co."


def test_extract_dominant_color_classifies_primary_colors():
    cases = [
        ((220, 30, 30), "red"),
        ((30, 170, 50), "green"),
        ((30, 90, 220), "blue"),
        ((245, 245, 245), "white"),
        ((20, 20, 20), "black"),
        ((235, 210, 30), "yellow"),
    ]
    for rgb, expected_label in cases:
        img = Image.new("RGB", (64, 64), color=rgb)
        label, hex_code = extract_dominant_color(img)
        assert label == expected_label, f"RGB {rgb}: got {label}, expected {expected_label}"
        assert hex_code.startswith("#") and len(hex_code) == 7


def test_convert_to_webp_resizes_large_image_preserving_aspect_ratio(tmp_path: Path):
    src = tmp_path / "large.jpg"
    dst = tmp_path / "out.webp"
    Image.new("RGB", (2560, 1280), color=(40, 120, 200)).save(src, format="JPEG")

    width, height, size_bytes = convert_to_webp(src, dst, max_edge=1280, quality=85)
    assert (width, height) == (1280, 640)
    assert size_bytes > 0 and dst.exists()
    with Image.open(dst) as out_img:
        assert out_img.format == "WEBP"
        assert out_img.size == (1280, 640)


def test_render_sources_markdown_includes_required_provenance_fields():
    records = [
        {
            "id": "img_001",
            "filename": "nature_01.webp",
            "category": "nature",
            "source_platform": "Wikimedia Commons",
            "original_url": "https://commons.wikimedia.org/wiki/File:Example.jpg",
            "author": "Jane Doe",
            "license": "CC BY-SA 4.0",
            "license_url": "https://creativecommons.org/licenses/by-sa/4.0",
            "attribution_required": True,
            "attribution_text": "Jane Doe, CC BY-SA 4.0, via Wikimedia Commons",
            "retrieved_at": "2026-12-09",
            "modified": True,
            "modifications": "Resized to <=1280px and converted to WebP (q=85)",
        }
    ]
    md = render_sources_markdown(records)
    for expected in [
        "img_001",
        "nature_01.webp",
        "Wikimedia Commons",
        "Jane Doe",
        "CC BY-SA 4.0",
        "2026-12-09",
        "Resized to <=1280px",
    ]:
        assert expected in md
