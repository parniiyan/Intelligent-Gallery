"""Image preprocessing: WebP conversion, dimensions, and dominant color extraction."""

from __future__ import annotations

import colorsys
import json
from pathlib import Path
from PIL import Image, ImageOps

from pipeline.licensing import render_sources_markdown


def _classify_rgb_to_bucket(r: int, g: int, b: int) -> str:
    """Map an RGB triple to a canonical dominant color bucket."""
    h, s, v = colorsys.rgb_to_hsv(r / 255.0, g / 255.0, b / 255.0)
    h_deg = h * 360.0

    if v < 0.16:
        return "black"
    if s < 0.14:
        if v > 0.82:
            return "white"
        return "gray"
    # Warm low-value hues look brown rather than red/orange/yellow
    if 15.0 <= h_deg < 48.0 and v < 0.55:
        return "brown"
    if h_deg < 15.0 or h_deg >= 340.0:
        return "red"
    if h_deg < 42.0:
        return "orange"
    if h_deg < 70.0:
        return "yellow"
    if h_deg < 168.0:
        return "green"
    if h_deg < 260.0:
        return "blue"
    return "purple"


def extract_dominant_color(img: Image.Image) -> tuple[str, str]:
    """Return (canonical_color_label, hex_code) for an image."""
    thumb = img.convert("RGB").resize((64, 64), Image.Resampling.BILINEAR)
    quantized = thumb.quantize(colors=6, method=Image.Quantize.MEDIANCUT)
    palette = quantized.getpalette() or []
    counts = sorted(quantized.getcolors() or [], reverse=True)
    if not counts:
        return "gray", "#808080"

    total_pixels = sum(c for c, _ in counts)
    candidates: list[tuple[int, tuple[int, int, int], float]] = []
    for count, idx in counts:
        rgb = (palette[idx * 3], palette[idx * 3 + 1], palette[idx * 3 + 2])
        _, sat, val = colorsys.rgb_to_hsv(rgb[0] / 255.0, rgb[1] / 255.0, rgb[2] / 255.0)
        candidates.append((count, rgb, sat if val > 0.16 else 0.0))

    # Prefer the most common chromatic cluster when chromatic pixels represent >= 20%
    chromatic = [c for c in candidates if c[2] >= 0.22]
    if chromatic and sum(c[0] for c in chromatic) / total_pixels >= 0.20:
        _, rgb, _ = chromatic[0]
    else:
        _, rgb, _ = candidates[0]

    label = _classify_rgb_to_bucket(*rgb)
    hex_code = f"#{rgb[0]:02x}{rgb[1]:02x}{rgb[2]:02x}"
    return label, hex_code


def convert_to_webp(
    src: Path, dst: Path, max_edge: int = 1280, quality: int = 85
) -> tuple[int, int, int]:
    """Normalize EXIF orientation, resize longest edge to <= max_edge, and save as WebP."""
    dst.parent.mkdir(parents=True, exist_ok=True)
    with Image.open(src) as raw_img:
        img = ImageOps.exif_transpose(raw_img).convert("RGB")
        w, h = img.size
        longest = max(w, h)
        if longest > max_edge:
            scale = max_edge / float(longest)
            new_size = (max(1, round(w * scale)), max(1, round(h * scale)))
            img = img.resize(new_size, Image.Resampling.LANCZOS)
        img.save(dst, format="WEBP", quality=quality, method=6)
        width, height = img.size
    return width, height, dst.stat().st_size


def preprocess_dataset(
    raw_manifest_path: Path,
    out_images_dir: Path,
    out_metadata_path: Path,
    sources_md_path: Path,
    max_edge: int = 1280,
    quality: int = 85,
) -> list[dict]:
    """Convert raw images to WebP, extract metadata/dominant colors, and write SOURCES.md."""
    raw_records = json.loads(raw_manifest_path.read_text(encoding="utf-8"))
    out_images_dir.mkdir(parents=True, exist_ok=True)

    processed: list[dict] = []
    for item in raw_records:
        raw_file = raw_manifest_path.parent / item["raw_filename"]
        webp_name = item["filename"]
        webp_path = out_images_dir / webp_name

        width, height, size_bytes = convert_to_webp(
            raw_file, webp_path, max_edge=max_edge, quality=quality
        )
        with Image.open(webp_path) as webp_img:
            color_label, color_hex = extract_dominant_color(webp_img)

        record = {
            "id": item["id"],
            "filename": webp_name,
            "category": item["category"],
            "width": width,
            "height": height,
            "file_size_bytes": size_bytes,
            "dominant_color": color_label,
            "dominant_color_hex": color_hex,
            "caption": "",
            "source_platform": item["source_platform"],
            "original_url": item["original_url"],
            "author": item["author"],
            "license": item["license"],
            "license_url": item.get("license_url", ""),
            "attribution_required": item["attribution_required"],
            "attribution_text": item["attribution_text"],
            "retrieved_at": item["retrieved_at"],
            "modified": True,
            "modifications": f"EXIF-normalized, resized to <={max_edge}px longest edge, converted to WebP (quality={quality})",
        }
        processed.append(record)

    out_metadata_path.parent.mkdir(parents=True, exist_ok=True)
    out_metadata_path.write_text(
        json.dumps({"version": "1.0.0", "count": len(processed), "images": processed}, indent=2, ensure_ascii=False),
        encoding="utf-8",
    )
    sources_md_path.write_text(render_sources_markdown(processed), encoding="utf-8")
    return processed
