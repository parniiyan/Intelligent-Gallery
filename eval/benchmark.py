"""Multilingual retrieval & no-match benchmark comparing Approach A1, A2, and B."""

from __future__ import annotations

import datetime as dt
import json
import platform
import time
from pathlib import Path
from typing import Any

import numpy as np
import torch
from PIL import Image

from eval.metrics import (
    calibrate_threshold,
    compute_no_match_metrics,
    compute_retrieval_metrics,
)

REPO_ROOT = Path(__file__).resolve().parent.parent
DATASET_META = REPO_ROOT / "dataset" / "metadata.json"
IMAGES_DIR = REPO_ROOT / "dataset" / "images"
BENCHMARK_JSON = REPO_ROOT / "eval" / "queries_fa_en.json"
RESULTS_JSON = REPO_ROOT / "eval" / "results.json"


def _l2_normalize(x: np.ndarray) -> np.ndarray:
    norms = np.linalg.norm(x, axis=-1, keepdims=True)
    return x / np.clip(norms, 1e-12, None)


def _rank_queries(
    text_embs: np.ndarray,
    image_embs: np.ndarray,
    image_ids: list[str],
    query_ids: list[str],
) -> tuple[dict[str, list[str]], dict[str, float]]:
    sims = text_embs @ image_embs.T  # (Q, N)
    rankings: dict[str, list[str]] = {}
    top1_scores: dict[str, float] = {}
    for idx, qid in enumerate(query_ids):
        row = sims[idx]
        order = np.argsort(-row)
        rankings[qid] = [image_ids[i] for i in order]
        top1_scores[qid] = float(row[order[0]])
    return rankings, top1_scores


def _evaluate_embeddings(
    image_embs: np.ndarray,
    image_ids: list[str],
    bench: dict[str, Any],
    encode_texts_fn,
    translate_fa_fn=None,
) -> dict[str, Any]:
    ret_queries = bench["retrieval_queries"]
    nm_queries = bench["no_match_queries"]
    gt = {q["id"]: set(q["relevant_ids"]) for q in ret_queries}

    en_ret_texts = [q["en"] for q in ret_queries]
    fa_ret_texts = [q["fa"] for q in ret_queries]
    en_nm_texts = [q["en"] for q in nm_queries]
    fa_nm_texts = [q["fa"] for q in nm_queries]

    # EN retrieval
    t0 = time.perf_counter()
    en_ret_embs = encode_texts_fn(en_ret_texts)
    en_latency_ms = (time.perf_counter() - t0) * 1000.0 / len(en_ret_texts)

    # FA retrieval (with optional translation)
    translations_log: list[dict[str, str]] = []
    translation_ms = 0.0
    if translate_fa_fn is not None:
        t_tr0 = time.perf_counter()
        fa_ret_input = translate_fa_fn(fa_ret_texts)
        fa_nm_input = translate_fa_fn(fa_nm_texts)
        translation_ms = (time.perf_counter() - t_tr0) * 1000.0 / (len(fa_ret_texts) + len(fa_nm_texts))
        for q, tr in zip(ret_queries, fa_ret_input):
            translations_log.append({"id": q["id"], "fa": q["fa"], "en_ref": q["en"], "translated": tr})
        for q, tr in zip(nm_queries, fa_nm_input):
            translations_log.append({"id": q["id"], "fa": q["fa"], "en_ref": q["en"], "translated": tr})
    else:
        fa_ret_input = fa_ret_texts
        fa_nm_input = fa_nm_texts

    t1 = time.perf_counter()
    fa_ret_embs = encode_texts_fn(fa_ret_input)
    fa_encode_ms = (time.perf_counter() - t1) * 1000.0 / len(fa_ret_input)

    en_nm_embs = encode_texts_fn(en_nm_texts)
    fa_nm_embs = encode_texts_fn(fa_nm_input)

    en_ret_ranks, en_ret_top1 = _rank_queries(en_ret_embs, image_embs, image_ids, [q["id"] for q in ret_queries])
    fa_ret_ranks, fa_ret_top1 = _rank_queries(fa_ret_embs, image_embs, image_ids, [q["id"] for q in ret_queries])
    _, en_nm_top1 = _rank_queries(en_nm_embs, image_embs, image_ids, [q["id"] for q in nm_queries])
    _, fa_nm_top1 = _rank_queries(fa_nm_embs, image_embs, image_ids, [q["id"] for q in nm_queries])

    en_metrics = compute_retrieval_metrics(en_ret_ranks, gt)
    fa_metrics = compute_retrieval_metrics(fa_ret_ranks, gt)

    # Calibrate no-match threshold jointly across EN+FA queries
    cal = calibrate_threshold(
        list(en_ret_top1.values()) + list(fa_ret_top1.values()),
        list(en_nm_top1.values()) + list(fa_nm_top1.values()),
    )
    en_nm_metrics = compute_no_match_metrics(en_nm_top1, cal["threshold"])
    fa_nm_metrics = compute_no_match_metrics(fa_nm_top1, cal["threshold"])

    # Collect failure cases (relevant not in top-1 for FA or EN)
    failures: list[dict[str, Any]] = []
    for q in ret_queries:
        qid = q["id"]
        rel = set(q["relevant_ids"])
        en_top1 = en_ret_ranks[qid][0]
        fa_top1 = fa_ret_ranks[qid][0]
        if en_top1 not in rel or fa_top1 not in rel:
            failures.append(
                {
                    "id": qid,
                    "en": q["en"],
                    "fa": q["fa"],
                    "expected": q["relevant_ids"],
                    "en_top3": en_ret_ranks[qid][:3],
                    "fa_top3": fa_ret_ranks[qid][:3],
                    "en_top1_score": round(en_ret_top1[qid], 4),
                    "fa_top1_score": round(fa_ret_top1[qid], 4),
                }
            )

    return {
        "en_retrieval": en_metrics,
        "fa_retrieval": fa_metrics,
        "fa_en_gap": {
            "recall@1": round(fa_metrics["recall@1"] - en_metrics["recall@1"], 4),
            "recall@5": round(fa_metrics["recall@5"] - en_metrics["recall@5"], 4),
            "mrr": round(fa_metrics["mrr"] - en_metrics["mrr"], 4),
        },
        "threshold_calibration": cal,
        "en_no_match": en_nm_metrics,
        "fa_no_match": fa_nm_metrics,
        "latency_ms": {
            "en_query_ms": round(en_latency_ms, 1),
            "fa_translation_ms": round(translation_ms, 1),
            "fa_encode_ms": round(fa_encode_ms, 1),
            "fa_end_to_end_ms": round(translation_ms + fa_encode_ms, 1),
        },
        "failure_cases": failures,
        "translations": translations_log,
    }


def eval_approach_a1_siglip2(images: list[tuple[str, Image.Image]], bench: dict[str, Any]) -> dict[str, Any]:
    from transformers import AutoModel, AutoProcessor

    ckpt = "google/siglip2-base-patch16-224"
    print(f"\n=== Evaluating Approach A1: {ckpt} ===")
    processor = AutoProcessor.from_pretrained(ckpt)
    model = AutoModel.from_pretrained(ckpt).eval()

    image_ids = [i for i, _ in images]
    pil_imgs = [im for _, im in images]

    t_img0 = time.perf_counter()
    img_vecs = []
    for im in pil_imgs:
        inp = processor(images=im, return_tensors="pt")
        with torch.no_grad():
            feat = model.get_image_features(**inp)
            if not isinstance(feat, torch.Tensor):
                feat = feat.pooler_output
        img_vecs.append(feat.numpy()[0])
    img_ms = (time.perf_counter() - t_img0) * 1000.0 / len(pil_imgs)
    image_embs = _l2_normalize(np.stack(img_vecs, axis=0))

    def encode_texts(texts: list[str]) -> np.ndarray:
        # SigLIP2 expects lowercase text and padding="max_length", max_length=64
        inp = processor(
            text=[t.lower() for t in texts],
            padding="max_length",
            max_length=64,
            truncation=True,
            return_tensors="pt",
        )
        with torch.no_grad():
            feat = model.get_text_features(**inp)
            if not isinstance(feat, torch.Tensor):
                feat = feat.pooler_output
        return _l2_normalize(feat.numpy())

    res = _evaluate_embeddings(image_embs, image_ids, bench, encode_texts)
    res["meta"] = {
        "approach": "A1: Native Multilingual (SigLIP 2 Base)",
        "checkpoint": ckpt,
        "license": "Apache-2.0",
        "embedding_dim": int(image_embs.shape[1]),
        "avg_image_encode_ms": round(img_ms, 1),
        "preprocessing": {
            "image_size": "224x224",
            "mean": [0.5, 0.5, 0.5],
            "std": [0.5, 0.5, 0.5],
            "tokenizer": "Gemma SentencePiece (256k vocab, lowercase, max_length=64, padding=max_length)",
        },
    }
    return res


def eval_approach_a2_mclip(images: list[tuple[str, Image.Image]], bench: dict[str, Any]) -> dict[str, Any]:
    from huggingface_hub import hf_hub_download
    from transformers import AutoModel, AutoTokenizer, CLIPModel, CLIPProcessor

    vision_ckpt = "openai/clip-vit-base-patch32"
    text_ckpt = "sentence-transformers/clip-ViT-B-32-multilingual-v1"
    print(f"\n=== Evaluating Approach A2: {text_ckpt} + {vision_ckpt} ===")

    clip_proc = CLIPProcessor.from_pretrained(vision_ckpt)
    clip_model = CLIPModel.from_pretrained(vision_ckpt).eval()

    tok = AutoTokenizer.from_pretrained(text_ckpt)
    text_backbone = AutoModel.from_pretrained(text_ckpt).eval()
    dense_path = hf_hub_download(text_ckpt, "2_Dense/pytorch_model.bin")
    dense_state = torch.load(dense_path, map_location="cpu", weights_only=True)
    dense_w = dense_state["linear.weight"]  # (512, 768)
    dense_b = dense_state.get("linear.bias")

    image_ids = [i for i, _ in images]
    pil_imgs = [im for _, im in images]

    t_img0 = time.perf_counter()
    img_vecs = []
    for im in pil_imgs:
        inp = clip_proc(images=im, return_tensors="pt")
        with torch.no_grad():
            feat = clip_model.get_image_features(**inp)
            if not isinstance(feat, torch.Tensor):
                feat = feat.pooler_output
        img_vecs.append(feat.numpy()[0])
    img_ms = (time.perf_counter() - t_img0) * 1000.0 / len(pil_imgs)
    image_embs = _l2_normalize(np.stack(img_vecs, axis=0))

    def encode_texts(texts: list[str]) -> np.ndarray:
        inp = tok(texts, padding=True, truncation=True, max_length=128, return_tensors="pt")
        with torch.no_grad():
            out = text_backbone(**inp).last_hidden_state
            mask = inp["attention_mask"].unsqueeze(-1).float()
            pooled = (out * mask).sum(dim=1) / mask.sum(dim=1).clamp(min=1e-9)
            proj = pooled @ dense_w.T
            if dense_b is not None:
                proj = proj + dense_b
        return _l2_normalize(proj.numpy())

    res = _evaluate_embeddings(image_embs, image_ids, bench, encode_texts)
    res["meta"] = {
        "approach": "A2: Native Multilingual DistilBERT-CLIP",
        "checkpoint": f"{text_ckpt} + {vision_ckpt}",
        "license": "Apache-2.0 (text) + MIT (vision)",
        "embedding_dim": int(image_embs.shape[1]),
        "avg_image_encode_ms": round(img_ms, 1),
        "preprocessing": {
            "image_size": "224x224 bicubic + center crop",
            "mean": [0.48145466, 0.4578275, 0.40821073],
            "std": [0.26862954, 0.26130258, 0.27577711],
            "tokenizer": "DistilBERT multilingual WordPiece (119k vocab, max_length=128, mean pool + linear 768->512)",
        },
    }
    return res, image_embs, clip_proc, clip_model, img_ms


def eval_approach_b_translate_clip(
    image_embs: np.ndarray,
    image_ids: list[str],
    clip_proc,
    clip_model,
    img_ms: float,
    bench: dict[str, Any],
) -> dict[str, Any]:
    from transformers import MarianMTModel, MarianTokenizer

    mt_ckpt = "Helsinki-NLP/opus-mt-mul-en"
    clip_ckpt = "openai/clip-vit-base-patch32"
    print(f"\n=== Evaluating Approach B: {mt_ckpt} -> {clip_ckpt} ===")

    mt_tok = MarianTokenizer.from_pretrained(mt_ckpt)
    mt_model = MarianMTModel.from_pretrained(mt_ckpt).eval()

    def translate_fa(texts: list[str]) -> list[str]:
        inp = mt_tok(texts, return_tensors="pt", padding=True, truncation=True)
        with torch.no_grad():
            gen = mt_model.generate(**inp, max_new_tokens=64)
        return [mt_tok.decode(g, skip_special_tokens=True) for g in gen]

    def encode_texts(texts: list[str]) -> np.ndarray:
        inp = clip_proc(text=texts, padding=True, truncation=True, max_length=77, return_tensors="pt")
        with torch.no_grad():
            feat = clip_model.get_text_features(**inp)
            if not isinstance(feat, torch.Tensor):
                feat = feat.pooler_output
        return _l2_normalize(feat.numpy())

    res = _evaluate_embeddings(image_embs, image_ids, bench, encode_texts, translate_fa_fn=translate_fa)
    res["meta"] = {
        "approach": "B: FA->EN Translation + English CLIP ViT-B/32",
        "checkpoint": f"{mt_ckpt} + {clip_ckpt}",
        "license": "CC-BY-4.0 / Apache-2.0 (MT eval proxy; ML Kit on Android) + MIT (CLIP)",
        "embedding_dim": int(image_embs.shape[1]),
        "avg_image_encode_ms": round(img_ms, 1),
        "preprocessing": {
            "image_size": "224x224 bicubic + center crop",
            "mean": [0.48145466, 0.4578275, 0.40821073],
            "std": [0.26862954, 0.26130258, 0.27577711],
            "tokenizer": "CLIP BPE (49k vocab, max_length=77) + FA->EN MT step",
        },
    }
    return res


def main() -> None:
    meta = json.loads(DATASET_META.read_text(encoding="utf-8"))
    bench = json.loads(BENCHMARK_JSON.read_text(encoding="utf-8"))

    images: list[tuple[str, Image.Image]] = []
    for item in meta["images"]:
        with Image.open(IMAGES_DIR / item["filename"]) as im:
            images.append((item["id"], im.convert("RGB")))
    image_ids = [i for i, _ in images]

    a1 = eval_approach_a1_siglip2(images, bench)
    a2, clip_img_embs, clip_proc, clip_model, clip_img_ms = eval_approach_a2_mclip(images, bench)
    b = eval_approach_b_translate_clip(clip_img_embs, image_ids, clip_proc, clip_model, clip_img_ms, bench)

    payload = {
        "run_date": dt.date.today().isoformat(),
        "environment": {
            "python": platform.python_version(),
            "platform": platform.platform(),
            "torch": torch.__version__,
        },
        "dataset_version": meta["version"],
        "dataset_count": meta["count"],
        "benchmark_version": bench["version"],
        "results": {
            "A1_siglip2": a1,
            "A2_mclip_distilbert": a2,
            "B_translate_clip": b,
        },
    }
    RESULTS_JSON.write_text(json.dumps(payload, indent=2, ensure_ascii=False), encoding="utf-8")

    print("\n=== SUMMARY ===")
    for key, r in payload["results"].items():
        en = r["en_retrieval"]
        fa = r["fa_retrieval"]
        nm_fa = r["fa_no_match"]
        lat = r["latency_ms"]
        print(
            f"{key:22s} | EN R@1={en['recall@1']:.2f} R@5={en['recall@5']:.2f} MRR={en['mrr']:.2f} | "
            f"FA R@1={fa['recall@1']:.2f} R@5={fa['recall@5']:.2f} MRR={fa['mrr']:.2f} | "
            f"Thr={nm_fa['threshold']:.3f} FA-FP={nm_fa['false_positive_rate']:.2f} | "
            f"FA Lat={lat['fa_end_to_end_ms']:.0f}ms"
        )


if __name__ == "__main__":
    main()
