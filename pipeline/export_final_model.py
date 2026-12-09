"""Finalize approved ADR-004 (Option A2) release bundle, FP16 gallery index,
held-out threshold validation (untuned 0.2664), cross-modal alignment evidence,
and Python->Kotlin reference parity vectors."""

from __future__ import annotations

import datetime as dt
import hashlib
import json
import shutil
from pathlib import Path
from typing import Any

import numpy as np
import onnxruntime as ort
from huggingface_hub import hf_hub_download
from PIL import Image
from transformers import AutoTokenizer, CLIPProcessor

from eval.metrics import compute_no_match_metrics, compute_retrieval_metrics

REPO_ROOT = Path(__file__).resolve().parent.parent
DATASET_META = REPO_ROOT / "dataset" / "metadata.json"
IMAGES_DIR = REPO_ROOT / "dataset" / "images"
EMBEDDINGS_BIN = REPO_ROOT / "dataset" / "embeddings.fp16.bin"
HELDOUT_JSON = REPO_ROOT / "eval" / "heldout_fa_en.json"
HELDOUT_RESULTS_JSON = REPO_ROOT / "eval" / "heldout_results.json"
PARITY_JSON = REPO_ROOT / "eval" / "reference_parity" / "parity_vectors.json"
CANDIDATE_DIR = REPO_ROOT / "release-models" / "candidates" / "a2_mclip"
RELEASE_DIR = REPO_ROOT / "release-models" / "v1.0.0"

VISION_CKPT = "openai/clip-vit-base-patch32"
VISION_REV = "3d74acf9a28c67741b2f4f2ea7635f0aaf6f0268"
TEXT_CKPT = "sentence-transformers/clip-ViT-B-32-multilingual-v1"
TEXT_REV = "58edf8cada9e398793dca955574a48cbb7f18be2"
PROVISIONAL_TEXT_THRESHOLD = 0.2664
MODEL_BUNDLE_VERSION = "1.0.0"


def _sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def _l2_normalize(x: np.ndarray) -> np.ndarray:
    norms = np.linalg.norm(x, axis=-1, keepdims=True)
    return x / np.clip(norms, 1e-12, None)


def _rank(text_embs: np.ndarray, img_embs: np.ndarray, img_ids: list[str], q_ids: list[str]):
    sims = text_embs @ img_embs.T
    ranks: dict[str, list[str]] = {}
    top1: dict[str, float] = {}
    for i, qid in enumerate(q_ids):
        order = np.argsort(-sims[i])
        ranks[qid] = [img_ids[j] for j in order]
        top1[qid] = float(sims[i, order[0]])
    return ranks, top1, sims


def main() -> None:
    RELEASE_DIR.mkdir(parents=True, exist_ok=True)
    PARITY_JSON.parent.mkdir(parents=True, exist_ok=True)

    # 1. Assemble final release bundle (vision_int8.onnx, text_int8.onnx, vocab.txt)
    vis_dst = RELEASE_DIR / "vision_int8.onnx"
    txt_dst = RELEASE_DIR / "text_int8.onnx"
    voc_dst = RELEASE_DIR / "vocab.txt"

    shutil.copy2(CANDIDATE_DIR / "vision_int8.onnx", vis_dst)
    shutil.copy2(CANDIDATE_DIR / "text_int8.onnx", txt_dst)
    vocab_cached = Path(hf_hub_download(TEXT_CKPT, "vocab.txt", revision=TEXT_REV))
    shutil.copy2(vocab_cached, voc_dst)

    # Read upstream model card snippet for provenance verification
    readme_cached = Path(hf_hub_download(TEXT_CKPT, "README.md", revision=TEXT_REV))
    readme_text = readme_cached.read_text(encoding="utf-8", errors="ignore")
    mentions_clip_vit_b32 = ("ViT-B-32" in readme_text or "clip-ViT-B-32" in readme_text)

    # 2. Compute FP16 L2-normalized gallery embeddings using the exact release vision_int8.onnx
    meta = json.loads(DATASET_META.read_text(encoding="utf-8"))
    clip_proc = CLIPProcessor.from_pretrained(VISION_CKPT, revision=VISION_REV)
    tok = AutoTokenizer.from_pretrained(TEXT_CKPT, revision=TEXT_REV)

    vis_sess = ort.InferenceSession(str(vis_dst), providers=["CPUExecutionProvider"])
    txt_sess = ort.InferenceSession(str(txt_dst), providers=["CPUExecutionProvider"])

    image_ids: list[str] = []
    img_vecs: list[np.ndarray] = []
    for item in meta["images"]:
        image_ids.append(item["id"])
        with Image.open(IMAGES_DIR / item["filename"]) as im:
            pv = clip_proc(images=im.convert("RGB"), return_tensors="np")["pixel_values"].astype(np.float32)
        vec = vis_sess.run(None, {"pixel_values": pv})[0][0]
        img_vecs.append(vec)

    img_embs_fp32 = _l2_normalize(np.stack(img_vecs, axis=0)).astype(np.float32)
    img_embs_fp16 = img_embs_fp32.astype(np.float16)
    EMBEDDINGS_BIN.write_bytes(img_embs_fp16.tobytes())

    # Reload FP16 -> FP32 so all downstream evaluations match Android's exact FP16 index!
    gallery_embs = np.frombuffer(EMBEDDINGS_BIN.read_bytes(), dtype=np.float16).reshape(len(image_ids), 512).astype(np.float32)
    gallery_embs = _l2_normalize(gallery_embs)

    def encode_texts(texts: list[str]) -> np.ndarray:
        inp = tok(texts, padding=True, truncation=True, max_length=128, return_tensors="np")
        out = txt_sess.run(
            None,
            {
                "input_ids": inp["input_ids"].astype(np.int64),
                "attention_mask": inp["attention_mask"].astype(np.int64),
            },
        )[0]
        return _l2_normalize(out.astype(np.float32))

    # 3. Cross-modal alignment evidence: caption-to-own-image vs caption-to-non-matching-image cosine
    captions = [item["caption"] for item in meta["images"]]
    cap_embs = encode_texts(captions)
    sim_matrix = cap_embs @ gallery_embs.T  # (60, 60)
    diag_scores = np.diag(sim_matrix)
    off_diag_mask = ~np.eye(len(image_ids), dtype=bool)
    off_diag_scores = sim_matrix[off_diag_mask]
    alignment_evidence = {
        "upstream_model_card_mentions_clip_vit_b32": mentions_clip_vit_b32,
        "text_checkpoint": f"{TEXT_CKPT}@{TEXT_REV}",
        "vision_checkpoint": f"{VISION_CKPT}@{VISION_REV}",
        "embedding_dim": 512,
        "matched_caption_image_mean_cosine": round(float(np.mean(diag_scores)), 4),
        "matched_caption_image_min_cosine": round(float(np.min(diag_scores)), 4),
        "mismatched_caption_image_mean_cosine": round(float(np.mean(off_diag_scores)), 4),
        "mismatched_caption_image_p95_cosine": round(float(np.percentile(off_diag_scores, 95)), 4),
        "alignment_margin_mean": round(float(np.mean(diag_scores) - np.mean(off_diag_scores)), 4),
        "caption_to_exact_image_recall@1": round(float(np.mean(np.argmax(sim_matrix, axis=1) == np.arange(len(image_ids)))), 4),
    }

    # 4. Held-out validation of the UNTUNED provisional threshold (0.2664)
    heldout = json.loads(HELDOUT_JSON.read_text(encoding="utf-8"))
    h_ret = heldout["retrieval_queries"]
    h_nm = heldout["no_match_queries"]
    h_gt = {q["id"]: set(q["relevant_ids"]) for q in h_ret}

    en_ret_ranks, en_ret_top1, _ = _rank(encode_texts([q["en"] for q in h_ret]), gallery_embs, image_ids, [q["id"] for q in h_ret])
    fa_ret_ranks, fa_ret_top1, _ = _rank(encode_texts([q["fa"] for q in h_ret]), gallery_embs, image_ids, [q["id"] for q in h_ret])
    _, en_nm_top1, _ = _rank(encode_texts([q["en"] for q in h_nm]), gallery_embs, image_ids, [q["id"] for q in h_nm])
    _, fa_nm_top1, _ = _rank(encode_texts([q["fa"] for q in h_nm]), gallery_embs, image_ids, [q["id"] for q in h_nm])

    en_ret_pass = sum(1 for s in en_ret_top1.values() if s >= PROVISIONAL_TEXT_THRESHOLD) / len(en_ret_top1)
    fa_ret_pass = sum(1 for s in fa_ret_top1.values() if s >= PROVISIONAL_TEXT_THRESHOLD) / len(fa_ret_top1)

    heldout_report = {
        "run_date": dt.date.today().isoformat(),
        "provisional_threshold_untuned": PROVISIONAL_TEXT_THRESHOLD,
        "sample_size": {"retrieval_pairs": len(h_ret), "no_match_pairs": len(h_nm), "total_queries": 2 * (len(h_ret) + len(h_nm))},
        "en_retrieval": compute_retrieval_metrics(en_ret_ranks, h_gt),
        "fa_retrieval": compute_retrieval_metrics(fa_ret_ranks, h_gt),
        "en_retrieval_pass_rate_at_threshold": round(en_ret_pass, 4),
        "fa_retrieval_pass_rate_at_threshold": round(fa_ret_pass, 4),
        "en_no_match": compute_no_match_metrics(en_nm_top1, PROVISIONAL_TEXT_THRESHOLD),
        "fa_no_match": compute_no_match_metrics(fa_nm_top1, PROVISIONAL_TEXT_THRESHOLD),
        "per_query_top1": {
            "en_retrieval": {k: round(v, 4) for k, v in en_ret_top1.items()},
            "fa_retrieval": {k: round(v, 4) for k, v in fa_ret_top1.items()},
            "en_no_match": {k: round(v, 4) for k, v in en_nm_top1.items()},
            "fa_no_match": {k: round(v, 4) for k, v in fa_nm_top1.items()},
        },
        "alignment_evidence": alignment_evidence,
    }
    HELDOUT_RESULTS_JSON.write_text(json.dumps(heldout_report, indent=2, ensure_ascii=False), encoding="utf-8")

    # 5. Reference parity vectors for Kotlin unit tests (M6 text & M7 image)
    parity_texts = [
        {"id": "T1_en", "text": "mountain lake landscape"},
        {"id": "T2_fa", "text": "منظره دریاچه کوهستانی"},
        {"id": "T3_en", "text": "cup of coffee on a table"},
        {"id": "T4_fa", "text": "فنجان قهوه روی میز"},
    ]
    text_parity_entries = []
    for entry in parity_texts:
        t_inp = tok(entry["text"], padding=False, truncation=True, max_length=128, return_tensors="np")
        ids = t_inp["input_ids"].astype(np.int64)
        mask = t_inp["attention_mask"].astype(np.int64)
        vec = _l2_normalize(txt_sess.run(None, {"input_ids": ids, "attention_mask": mask})[0].astype(np.float32))[0]
        scores = gallery_embs @ vec
        top5_idx = np.argsort(-scores)[:5]
        text_parity_entries.append(
            {
                "id": entry["id"],
                "text": entry["text"],
                "input_ids": ids[0].tolist(),
                "attention_mask": mask[0].tolist(),
                "embedding_first_16": [round(float(x), 6) for x in vec[:16]],
                "embedding_l2_norm": round(float(np.linalg.norm(vec)), 6),
                "top5": [{"image_id": image_ids[i], "similarity": round(float(scores[i]), 5)} for i in top5_idx],
            }
        )

    image_parity_entries = []
    for sample_img_id in ("img_001", "img_034"):
        item = next(x for x in meta["images"] if x["id"] == sample_img_id)
        with Image.open(IMAGES_DIR / item["filename"]) as im:
            pv = clip_proc(images=im.convert("RGB"), return_tensors="np")["pixel_values"].astype(np.float32)
        vec = _l2_normalize(vis_sess.run(None, {"pixel_values": pv})[0].astype(np.float32))[0]
        scores = gallery_embs @ vec
        top5_idx = np.argsort(-scores)[:5]
        image_parity_entries.append(
            {
                "image_id": sample_img_id,
                "filename": item["filename"],
                "tensor_shape": list(pv.shape),
                "tensor_mean": round(float(np.mean(pv)), 6),
                "tensor_std": round(float(np.std(pv)), 6),
                "tensor_first_16": [round(float(x), 6) for x in pv.reshape(-1)[:16]],
                "embedding_first_16": [round(float(x), 6) for x in vec[:16]],
                "top5": [{"image_id": image_ids[i], "similarity": round(float(scores[i]), 5)} for i in top5_idx],
            }
        )

    parity_payload = {
        "model_bundle_version": MODEL_BUNDLE_VERSION,
        "embedding_dim": 512,
        "embeddings_file": "dataset/embeddings.fp16.bin",
        "embeddings_sha256": _sha256(EMBEDDINGS_BIN),
        "preprocessing": {
            "image_resize_shortest_edge": 224,
            "image_interpolation": "bicubic",
            "image_crop_size": 224,
            "image_mean": [0.48145466, 0.4578275, 0.40821073],
            "image_std": [0.26862954, 0.26130258, 0.27577711],
            "text_tokenizer": "WordPiece (multilingual cased/uncased vocab.txt, do_lower_case=False, max_length=128)",
        },
        "text_parity": text_parity_entries,
        "image_parity": image_parity_entries,
    }
    PARITY_JSON.write_text(json.dumps(parity_payload, indent=2, ensure_ascii=False), encoding="utf-8")

    # 6. Versioned manifest.json for Android ModelDownloadManager (GitHub Releases)
    files_manifest = []
    total_bytes = 0
    for fpath in (vis_dst, txt_dst, voc_dst):
        sz = fpath.stat().st_size
        total_bytes += sz
        files_manifest.append(
            {
                "filename": fpath.name,
                "size_bytes": sz,
                "sha256": _sha256(fpath),
            }
        )

    manifest = {
        "version": MODEL_BUNDLE_VERSION,
        "created_at": dt.date.today().isoformat(),
        "model_id": "a2-multilingual-distilbert-clip-int8",
        "embedding_dim": 512,
        "provisional_text_threshold": PROVISIONAL_TEXT_THRESHOLD,
        "total_size_bytes": total_bytes,
        "total_size_mb": round(total_bytes / (1024 * 1024), 2),
        "checkpoints": {
            "text": {"id": TEXT_CKPT, "revision": TEXT_REV, "license": "Apache-2.0"},
            "vision": {"id": VISION_CKPT, "revision": VISION_REV, "license": "MIT"},
        },
        "files": files_manifest,
    }
    (RELEASE_DIR / "manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    # Also save a tracked copy of manifest.json in pipeline/model_manifest.json for the Android build
    (REPO_ROOT / "pipeline" / "model_manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")

    print("Alignment evidence:", json.dumps(alignment_evidence, indent=2))
    print("Held-out validation:", json.dumps({k: v for k, v in heldout_report.items() if k != "alignment_evidence"}, indent=2))
    print(f"Manifest total size: {manifest['total_size_mb']} MB ({total_bytes} bytes)")
    print(f"FP16 gallery embeddings: {EMBEDDINGS_BIN.stat().st_size} bytes")


if __name__ == "__main__":
    main()
