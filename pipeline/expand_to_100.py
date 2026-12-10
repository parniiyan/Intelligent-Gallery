"""Remove/replace img_037 (food_07.webp), expand dataset to 100 verified open-license
Wikimedia Commons photos, recompute 17-color perceptual dominant colors, rebuild
SOURCES.md, re-encode 100x512 FP16 vision embeddings, and sync Android assets."""

from __future__ import annotations

import datetime as dt
import json
import shutil
import time
from pathlib import Path

import numpy as np
import onnxruntime as ort
import requests
from PIL import Image
from transformers import CLIPProcessor

from pipeline.fetch_dataset import USER_AGENT, _extract_candidate, _search_commons
from pipeline.licensing import render_sources_markdown
from pipeline.preprocess import convert_to_webp, extract_dominant_color

REPO_ROOT = Path(__file__).resolve().parent.parent
META_PATH = REPO_ROOT / "dataset" / "metadata.json"
IMAGES_DIR = REPO_ROOT / "dataset" / "images"
RAW_DIR = REPO_ROOT / "dataset" / "raw"
SOURCES_MD = REPO_ROOT / "SOURCES.md"
EMBEDDINGS_BIN = REPO_ROOT / "dataset" / "embeddings.fp16.bin"
ASSETS_DIR = REPO_ROOT / "android" / "app" / "src" / "main" / "assets"
VISION_ONNX = REPO_ROOT / "release-models" / "v1.0.0" / "vision_int8.onnx"
VISION_CKPT = "openai/clip-vit-base-patch32"
VISION_REV = "3d74acf9a28c67741b2f4f2ea7635f0aaf6f0268"

# 24 diverse new topics (up to 2 per query, stops cleanly at 100 total photos)
EXPANSION_QUERIES: list[tuple[str, str]] = [
    ("flowers", "cherry blossom sakura"),
    ("flowers", "lavender field purple"),
    ("flowers", "sunflower flower"),
    ("flowers", "red rose flower"),
    ("nature", "tropical beach lagoon"),
    ("nature", "winter snow forest"),
    ("animals", "butterfly flower"),
    ("animals", "white swan lake"),
    ("animals", "red fox wildlife"),
    ("animals", "african elephant"),
    ("vehicles", "vintage classic car"),
    ("vehicles", "passenger train railway"),
    ("vehicles", "sailboat ocean"),
    ("vehicles", "hot air balloon"),
    ("food", "spaghetti pasta dish"),
    ("food", "cup of tea teapot"),
    ("food", "fresh strawberries"),
    ("food", "chocolate dessert"),
    ("architecture", "tokyo night street"),
    ("architecture", "lighthouse ocean coast"),
    ("culture", "library bookshelf books"),
    ("music", "grand piano concert"),
    ("music", "violin musical instrument"),
    ("sports", "surfing ocean wave"),
]


def _fetch_one(session: requests.Session, query: str, seen_urls: set[str]) -> tuple[dict, bytes] | None:
    pages = _search_commons(session, query, limit=20)
    for page in pages:
        cand = _extract_candidate(page)
        if not cand or cand["original_url"] in seen_urls:
            continue
        try:
            r = session.get(cand["download_url"], timeout=25)
            if r.status_code == 200 and len(r.content) >= 18_000:
                return cand, r.content
        except Exception:
            continue
    return None


def main() -> None:
    RAW_DIR.mkdir(parents=True, exist_ok=True)
    today = dt.date.today().isoformat()
    data = json.loads(META_PATH.read_text(encoding="utf-8"))
    images: list[dict] = data["images"]
    seen_urls: set[str] = {x["original_url"] for x in images}

    session = requests.Session()
    session.headers.update({"User-Agent": USER_AGENT})

    # 1. Replace img_037 (food_07.webp) with a clean bakery croissant/pastry photo
    print("Replacing img_037 (food_07.webp)...")
    rep = _fetch_one(session, "croissant pastry", seen_urls) or _fetch_one(session, "bakery bread", seen_urls)
    assert rep is not None, "Could not fetch replacement for img_037"
    cand, content = rep
    seen_urls.add(cand["original_url"])
    raw_tmp = RAW_DIR / "replace_img_037.jpg"
    raw_tmp.write_bytes(content)
    webp_37 = IMAGES_DIR / "food_07.webp"
    w, h, sz = convert_to_webp(raw_tmp, webp_37, max_edge=1024, quality=80)
    with Image.open(webp_37) as im:
        col_label, col_hex = extract_dominant_color(im)

    for item in images:
        if item["id"] == "img_037":
            item.update(
                {
                    "width": w,
                    "height": h,
                    "file_size_bytes": sz,
                    "dominant_color": col_label,
                    "dominant_color_hex": col_hex,
                    "caption": "",
                    "original_url": cand["original_url"],
                    "author": cand["author"],
                    "license": cand["license"],
                    "license_url": cand["license_url"],
                    "attribution_required": cand["attribution_required"],
                    "attribution_text": cand["attribution_text"],
                    "retrieved_at": today,
                    "modified": True,
                    "modifications": "EXIF-normalized, resized to <=1024px longest edge, converted to WebP (quality=80)",
                }
            )
            print(f"  Replaced img_037 -> {cand['title']} ({cand['license']})")
            break

    # 2. Fetch 40 new diverse images until len(images) == 100
    next_idx = len(images) + 1
    q_idx = 0
    while len(images) < 100 and q_idx < len(EXPANSION_QUERIES):
        prefix, query = EXPANSION_QUERIES[q_idx]
        q_idx += 1
        pages = _search_commons(session, query, limit=18)
        taken = 0
        for page in pages:
            if taken >= 2 or len(images) >= 100:
                break
            cand = _extract_candidate(page)
            if not cand or cand["original_url"] in seen_urls:
                continue
            try:
                r = session.get(cand["download_url"], timeout=25)
                if r.status_code != 200 or len(r.content) < 18_000:
                    continue
            except Exception:
                continue

            seen_urls.add(cand["original_url"])
            img_id = f"img_{next_idx:03d}"
            filename = f"{prefix}_{next_idx:03d}.webp"
            raw_path = RAW_DIR / f"{img_id}.jpg"
            raw_path.write_bytes(r.content)
            webp_path = IMAGES_DIR / filename

            w, h, sz = convert_to_webp(raw_path, webp_path, max_edge=1024, quality=80)
            with Image.open(webp_path) as im:
                col_label, col_hex = extract_dominant_color(im)

            images.append(
                {
                    "id": img_id,
                    "filename": filename,
                    "category": prefix,
                    "categories": [prefix],
                    "width": w,
                    "height": h,
                    "file_size_bytes": sz,
                    "dominant_color": col_label,
                    "dominant_color_hex": col_hex,
                    "caption": "",
                    "source_platform": "Wikimedia Commons",
                    "original_url": cand["original_url"],
                    "author": cand["author"],
                    "license": cand["license"],
                    "license_url": cand["license_url"],
                    "attribution_required": cand["attribution_required"],
                    "attribution_text": cand["attribution_text"],
                    "retrieved_at": today,
                    "modified": True,
                    "modifications": "EXIF-normalized, resized to <=1024px longest edge, converted to WebP (quality=80)",
                }
            )
            taken += 1
            next_idx += 1
            time.sleep(0.12)
        print(f"  Query '{query}': +{taken} (total={len(images)}/100)")

    assert len(images) == 100, f"Expected 100 images, got {len(images)}"

    # 3. Recompute 17-color perceptual dominant colors across ALL 100 images
    color_counts: dict[str, int] = {}
    for item in images:
        with Image.open(IMAGES_DIR / item["filename"]) as im:
            c_label, c_hex = extract_dominant_color(im)
        item["dominant_color"] = c_label
        item["dominant_color_hex"] = c_hex
        color_counts[c_label] = color_counts.get(c_label, 0) + 1
    print("17-color distribution across 100 images:", dict(sorted(color_counts.items(), key=lambda kv: -kv[1])))

    data["count"] = len(images)
    data["version"] = "2.0.0"
    META_PATH.write_text(json.dumps(data, indent=2, ensure_ascii=False), encoding="utf-8")
    SOURCES_MD.write_text(render_sources_markdown(images), encoding="utf-8")

    # 4. Recompute 100x512 FP16 vision embeddings using exact release vision_int8.onnx
    print("Encoding 100 images with vision_int8.onnx...")
    clip_proc = CLIPProcessor.from_pretrained(VISION_CKPT, revision=VISION_REV)
    vis_sess = ort.InferenceSession(str(VISION_ONNX), providers=["CPUExecutionProvider"])
    vecs = []
    for item in images:
        with Image.open(IMAGES_DIR / item["filename"]) as im:
            pv = clip_proc(images=im.convert("RGB"), return_tensors="np")["pixel_values"].astype(np.float32)
        v = vis_sess.run(None, {"pixel_values": pv})[0][0].astype(np.float32)
        v /= max(float(np.linalg.norm(v)), 1e-12)
        vecs.append(v)

    mat = np.stack(vecs, axis=0).astype(np.float16)
    EMBEDDINGS_BIN.write_bytes(mat.tobytes())
    print(f"Saved dataset/embeddings.fp16.bin ({EMBEDDINGS_BIN.stat().st_size} bytes)")

    # 5. Sync all 100 WebP images + embeddings.fp16.bin to Android assets/
    assets_imgs = ASSETS_DIR / "images"
    assets_imgs.mkdir(parents=True, exist_ok=True)
    for existing in assets_imgs.glob("*.webp"):
        existing.unlink()
    for item in images:
        shutil.copy2(IMAGES_DIR / item["filename"], assets_imgs / item["filename"])
    shutil.copy2(EMBEDDINGS_BIN, ASSETS_DIR / "embeddings.fp16.bin")

    total_mb = sum(x["file_size_bytes"] for x in images) / (1024 * 1024)
    print(f"Synced 100 WebP images ({total_mb:.2f} MB) + embeddings.fp16.bin to Android assets/")


if __name__ == "__main__":
    main()
