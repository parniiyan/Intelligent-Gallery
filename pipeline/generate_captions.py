"""Offline automatic image captioning using Salesforce/blip-image-captioning-base (BSD-3-Clause)."""

from __future__ import annotations

import datetime as dt
import json
import re
import time
from pathlib import Path
from typing import Any
from PIL import Image

DEFAULT_CHECKPOINT = "Salesforce/blip-image-captioning-base"
DEFAULT_LICENSE = "BSD-3-Clause"
_WS_RE = re.compile(r"\s+")


def clean_caption(raw: str) -> str:
    """Normalize spacing, capitalize first letter, and ensure trailing period."""
    text = _WS_RE.sub(" ", (raw or "")).strip()
    if not text:
        return ""
    text = text[0].upper() + text[1:]
    if text[-1] not in ".!?":
        text += "."
    return text


def apply_captions_to_metadata(
    metadata_path: Path,
    captions_by_id: dict[str, str],
    model_info: dict[str, Any],
) -> dict[str, Any]:
    """Persist cleaned captions and captioning model provenance to metadata.json."""
    data = json.loads(metadata_path.read_text(encoding="utf-8"))
    data["caption_model"] = model_info
    for item in data["images"]:
        if item["id"] in captions_by_id:
            item["caption"] = clean_caption(captions_by_id[item["id"]])
    metadata_path.write_text(
        json.dumps(data, indent=2, ensure_ascii=False), encoding="utf-8"
    )
    return data


def generate_captions(
    repo_root: Path,
    checkpoint: str = DEFAULT_CHECKPOINT,
    max_new_tokens: int = 35,
) -> dict[str, Any]:
    """Run BLIP image captioning over all dataset images and update dataset/metadata.json."""
    import torch
    from transformers import BlipForConditionalGeneration, BlipProcessor

    metadata_path = repo_root / "dataset" / "metadata.json"
    images_dir = repo_root / "dataset" / "images"
    data = json.loads(metadata_path.read_text(encoding="utf-8"))

    device = "cuda" if torch.cuda.is_available() else "cpu"
    print(f"Loading {checkpoint} on {device}...")
    processor = BlipProcessor.from_pretrained(checkpoint)
    model = BlipForConditionalGeneration.from_pretrained(checkpoint).to(device)
    model.eval()

    revision = getattr(model.config, "_commit_hash", "unknown") or "unknown"
    captions_by_id: dict[str, str] = {}
    latencies_ms: list[float] = []

    for idx, item in enumerate(data["images"], start=1):
        img_path = images_dir / item["filename"]
        with Image.open(img_path) as img:
            rgb = img.convert("RGB")
            t0 = time.perf_counter()
            inputs = processor(images=rgb, return_tensors="pt").to(device)
            with torch.no_grad():
                out_ids = model.generate(
                    **inputs,
                    max_new_tokens=max_new_tokens,
                    num_beams=3,
                )
            caption = processor.decode(out_ids[0], skip_special_tokens=True)
            elapsed_ms = (time.perf_counter() - t0) * 1000.0
            latencies_ms.append(elapsed_ms)
            cleaned = clean_caption(caption)
            captions_by_id[item["id"]] = cleaned
            print(f"[{idx:02d}/{len(data['images'])}] {item['id']} ({item['filename']}): {cleaned} ({elapsed_ms:.0f} ms)")

    model_info = {
        "checkpoint": checkpoint,
        "revision": revision,
        "license": DEFAULT_LICENSE,
        "device": device,
        "num_beams": 3,
        "max_new_tokens": max_new_tokens,
        "avg_latency_ms": round(sum(latencies_ms) / max(1, len(latencies_ms)), 1),
        "generated_at": dt.date.today().isoformat(),
    }
    return apply_captions_to_metadata(metadata_path, captions_by_id, model_info)


if __name__ == "__main__":
    root = Path(__file__).resolve().parent.parent
    result = generate_captions(root)
    print(f"Done. Captioned {len(result['images'])} images (avg {result['caption_model']['avg_latency_ms']} ms/img).")
