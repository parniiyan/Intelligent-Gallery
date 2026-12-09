"""Export candidate models A1 (SigLIP2) and A2 (Multilingual DistilBERT-CLIP) to ONNX INT8,
inspect operators, measure disk sizes, and evaluate FP32 vs INT8 accuracy degradation."""

from __future__ import annotations

import json
import shutil
import tempfile
import time
from pathlib import Path
from typing import Any

import numpy as np
import onnx
import onnxruntime as ort
from onnxruntime.quantization import QuantType, quantize_dynamic
import torch
import torch.nn as nn
from PIL import Image

from eval.benchmark import (
    BENCHMARK_JSON,
    DATASET_META,
    IMAGES_DIR,
    REPO_ROOT,
    _evaluate_embeddings,
    _l2_normalize,
)

OUT_DIR = REPO_ROOT / "release-models" / "candidates"
ONNX_EVAL_JSON = REPO_ROOT / "eval" / "onnx_eval.json"


def _inspect_onnx(path: Path) -> dict[str, Any]:
    model = onnx.load(str(path), load_external_data=False)
    ops = sorted({n.op_type for n in model.graph.node})
    opsets = {op.domain or "ai.onnx": op.version for op in model.opset_import}
    size_mb = path.stat().st_size / (1024 * 1024)
    return {"file": path.name, "size_mb": round(size_mb, 2), "opsets": opsets, "op_count": len(ops), "ops": ops}


def _export_and_quantize(
    module: nn.Module,
    dummy_inputs: tuple[torch.Tensor, ...],
    input_names: list[str],
    output_names: list[str],
    dynamic_axes: dict[str, dict[int, str]],
    fp32_path: Path,
    int8_path: Path,
) -> dict[str, Any]:
    fp32_path.parent.mkdir(parents=True, exist_ok=True)
    # Use an ASCII temp directory because ONNX C++ shape inference struggles with non-ASCII Windows paths
    with tempfile.TemporaryDirectory(prefix="ig_onnx_") as tmp_dir:
        tmp_fp32 = Path(tmp_dir) / fp32_path.name
        tmp_int8 = Path(tmp_dir) / int8_path.name
        torch.onnx.export(
            module,
            dummy_inputs,
            str(tmp_fp32),
            input_names=input_names,
            output_names=output_names,
            dynamic_axes=dynamic_axes,
            opset_version=17,
            do_constant_folding=True,
            dynamo=False,
        )
        quantize_dynamic(
            model_input=str(tmp_fp32),
            model_output=str(tmp_int8),
            weight_type=QuantType.QUInt8,
        )
        fp32_info = _inspect_onnx(tmp_fp32)
        int8_info = _inspect_onnx(tmp_int8)
        shutil.copy2(tmp_int8, int8_path)
    return {"fp32": fp32_info, "int8": int8_info}


class _ClipVisionWrapper(nn.Module):
    def __init__(self, clip_model):
        super().__init__()
        self.clip_model = clip_model

    def forward(self, pixel_values: torch.Tensor) -> torch.Tensor:
        out = self.clip_model.get_image_features(pixel_values=pixel_values)
        return out if isinstance(out, torch.Tensor) else out.pooler_output


class _MClipTextWrapper(nn.Module):
    def __init__(self, backbone, dense_w: torch.Tensor, dense_b: torch.Tensor | None):
        super().__init__()
        self.backbone = backbone
        self.proj = nn.Linear(dense_w.shape[1], dense_w.shape[0], bias=dense_b is not None)
        with torch.no_grad():
            self.proj.weight.copy_(dense_w)
            if dense_b is not None:
                self.proj.bias.copy_(dense_b)

    def forward(self, input_ids: torch.Tensor, attention_mask: torch.Tensor) -> torch.Tensor:
        hidden = self.backbone(input_ids=input_ids, attention_mask=attention_mask).last_hidden_state
        mask = attention_mask.unsqueeze(-1).float()
        pooled = (hidden * mask).sum(dim=1) / mask.sum(dim=1).clamp(min=1e-9)
        return self.proj(pooled)


class _SiglipVisionWrapper(nn.Module):
    def __init__(self, model):
        super().__init__()
        self.model = model

    def forward(self, pixel_values: torch.Tensor) -> torch.Tensor:
        out = self.model.get_image_features(pixel_values=pixel_values)
        return out if isinstance(out, torch.Tensor) else out.pooler_output


class _SiglipTextWrapper(nn.Module):
    def __init__(self, model):
        super().__init__()
        self.model = model

    def forward(self, input_ids: torch.Tensor) -> torch.Tensor:
        out = self.model.get_text_features(input_ids=input_ids)
        return out if isinstance(out, torch.Tensor) else out.pooler_output


def run_a2_onnx(images: list[tuple[str, Image.Image]], bench: dict[str, Any]) -> dict[str, Any]:
    from huggingface_hub import hf_hub_download
    from transformers import AutoModel, AutoTokenizer, CLIPModel, CLIPProcessor

    print("\n=== Exporting & Quantizing A2 (Multilingual DistilBERT-CLIP) ===")
    vision_ckpt = "openai/clip-vit-base-patch32"
    text_ckpt = "sentence-transformers/clip-ViT-B-32-multilingual-v1"

    clip_proc = CLIPProcessor.from_pretrained(vision_ckpt)
    clip_model = CLIPModel.from_pretrained(vision_ckpt).eval()
    tok = AutoTokenizer.from_pretrained(text_ckpt)
    text_backbone = AutoModel.from_pretrained(text_ckpt).eval()
    dense_path = hf_hub_download(text_ckpt, "2_Dense/pytorch_model.bin")
    dense_state = torch.load(dense_path, map_location="cpu", weights_only=True)

    a2_dir = OUT_DIR / "a2_mclip"
    vis_wrapper = _ClipVisionWrapper(clip_model).eval()
    txt_wrapper = _MClipTextWrapper(text_backbone, dense_state["linear.weight"], dense_state.get("linear.bias")).eval()

    dummy_img = torch.randn(1, 3, 224, 224)
    vis_meta = _export_and_quantize(
        vis_wrapper,
        (dummy_img,),
        ["pixel_values"],
        ["image_embeds"],
        {"pixel_values": {0: "batch"}, "image_embeds": {0: "batch"}},
        a2_dir / "vision_fp32.onnx",
        a2_dir / "vision_int8.onnx",
    )

    dummy_tok = tok(["mountain lake"], padding="max_length", max_length=64, truncation=True, return_tensors="pt")
    txt_meta = _export_and_quantize(
        txt_wrapper,
        (dummy_tok["input_ids"], dummy_tok["attention_mask"]),
        ["input_ids", "attention_mask"],
        ["text_embeds"],
        {
            "input_ids": {0: "batch", 1: "seq"},
            "attention_mask": {0: "batch", 1: "seq"},
            "text_embeds": {0: "batch"},
        },
        a2_dir / "text_fp32.onnx",
        a2_dir / "text_int8.onnx",
    )

    # Evaluate INT8 ONNX on full 60 images + 30 queries
    vis_sess = ort.InferenceSession(str(a2_dir / "vision_int8.onnx"), providers=["CPUExecutionProvider"])
    txt_sess = ort.InferenceSession(str(a2_dir / "text_int8.onnx"), providers=["CPUExecutionProvider"])

    image_ids = [i for i, _ in images]
    t0 = time.perf_counter()
    ort_img_vecs = []
    pt_img_vecs = []
    for _, im in images:
        pv = clip_proc(images=im, return_tensors="pt")["pixel_values"]
        ort_v = vis_sess.run(None, {"pixel_values": pv.numpy()})[0][0]
        ort_img_vecs.append(ort_v)
        with torch.no_grad():
            pt_img_vecs.append(vis_wrapper(pv).numpy()[0])
    img_ms = (time.perf_counter() - t0) * 1000.0 / len(images)

    ort_img_embs = _l2_normalize(np.stack(ort_img_vecs, axis=0))
    pt_img_embs = _l2_normalize(np.stack(pt_img_vecs, axis=0))
    img_cos_parity = float(np.mean(np.sum(ort_img_embs * pt_img_embs, axis=-1)))

    def encode_texts_ort(texts: list[str]) -> np.ndarray:
        inp = tok(texts, padding=True, truncation=True, max_length=128, return_tensors="np")
        out = txt_sess.run(
            None,
            {
                "input_ids": inp["input_ids"].astype(np.int64),
                "attention_mask": inp["attention_mask"].astype(np.int64),
            },
        )[0]
        return _l2_normalize(out)

    # Text parity check on 4 sample FA/EN queries
    sample_texts = ["mountain lake landscape", "منظره دریاچه کوهستانی", "cup of coffee on a table", "فنجان قهوه روی میز"]
    ort_txt_sample = encode_texts_ort(sample_texts)
    pt_inp = tok(sample_texts, padding=True, truncation=True, max_length=128, return_tensors="pt")
    with torch.no_grad():
        pt_txt_sample = _l2_normalize(txt_wrapper(pt_inp["input_ids"], pt_inp["attention_mask"]).numpy())
    txt_cos_parity = float(np.mean(np.sum(ort_txt_sample * pt_txt_sample, axis=-1)))

    eval_res = _evaluate_embeddings(ort_img_embs, image_ids, bench, encode_texts_ort)
    return {
        "vision_onnx": vis_meta,
        "text_onnx": txt_meta,
        "total_int8_mb": round(vis_meta["int8"]["size_mb"] + txt_meta["int8"]["size_mb"], 2),
        "avg_image_int8_ms": round(img_ms, 1),
        "fp32_vs_int8_cosine_parity": {
            "image_mean_cosine": round(img_cos_parity, 5),
            "text_mean_cosine": round(txt_cos_parity, 5),
        },
        "int8_eval": eval_res,
    }


def run_a1_onnx(images: list[tuple[str, Image.Image]], bench: dict[str, Any]) -> dict[str, Any]:
    from transformers import AutoModel, AutoProcessor

    print("\n=== Exporting & Quantizing A1 (SigLIP 2 Base) ===")
    ckpt = "google/siglip2-base-patch16-224"
    proc = AutoProcessor.from_pretrained(ckpt)
    model = AutoModel.from_pretrained(ckpt).eval()

    a1_dir = OUT_DIR / "a1_siglip2"
    vis_wrapper = _SiglipVisionWrapper(model).eval()
    txt_wrapper = _SiglipTextWrapper(model).eval()

    dummy_img = torch.randn(1, 3, 224, 224)
    vis_meta = _export_and_quantize(
        vis_wrapper,
        (dummy_img,),
        ["pixel_values"],
        ["image_embeds"],
        {"pixel_values": {0: "batch"}, "image_embeds": {0: "batch"}},
        a1_dir / "vision_fp32.onnx",
        a1_dir / "vision_int8.onnx",
    )

    dummy_ids = proc(text=["mountain lake"], padding="max_length", max_length=64, truncation=True, return_tensors="pt")["input_ids"]
    txt_meta = _export_and_quantize(
        txt_wrapper,
        (dummy_ids,),
        ["input_ids"],
        ["text_embeds"],
        {"input_ids": {0: "batch"}, "text_embeds": {0: "batch"}},
        a1_dir / "text_fp32.onnx",
        a1_dir / "text_int8.onnx",
    )

    vis_sess = ort.InferenceSession(str(a1_dir / "vision_int8.onnx"), providers=["CPUExecutionProvider"])
    txt_sess = ort.InferenceSession(str(a1_dir / "text_int8.onnx"), providers=["CPUExecutionProvider"])

    image_ids = [i for i, _ in images]
    t0 = time.perf_counter()
    ort_img_vecs = []
    pt_img_vecs = []
    for _, im in images:
        pv = proc(images=im, return_tensors="pt")["pixel_values"]
        ort_v = vis_sess.run(None, {"pixel_values": pv.numpy()})[0][0]
        ort_img_vecs.append(ort_v)
        with torch.no_grad():
            pt_img_vecs.append(vis_wrapper(pv).numpy()[0])
    img_ms = (time.perf_counter() - t0) * 1000.0 / len(images)

    ort_img_embs = _l2_normalize(np.stack(ort_img_vecs, axis=0))
    pt_img_embs = _l2_normalize(np.stack(pt_img_vecs, axis=0))
    img_cos_parity = float(np.mean(np.sum(ort_img_embs * pt_img_embs, axis=-1)))

    def encode_texts_ort(texts: list[str]) -> np.ndarray:
        inp = proc(text=[t.lower() for t in texts], padding="max_length", max_length=64, truncation=True, return_tensors="np")
        out = txt_sess.run(None, {"input_ids": inp["input_ids"].astype(np.int64)})[0]
        return _l2_normalize(out)

    sample_texts = ["mountain lake landscape", "منظره دریاچه کوهستانی", "cup of coffee on a table", "فنجان قهوه روی میز"]
    ort_txt_sample = encode_texts_ort(sample_texts)
    pt_inp = proc(text=[t.lower() for t in sample_texts], padding="max_length", max_length=64, truncation=True, return_tensors="pt")
    with torch.no_grad():
        pt_txt_sample = _l2_normalize(txt_wrapper(pt_inp["input_ids"]).numpy())
    txt_cos_parity = float(np.mean(np.sum(ort_txt_sample * pt_txt_sample, axis=-1)))

    eval_res = _evaluate_embeddings(ort_img_embs, image_ids, bench, encode_texts_ort)
    return {
        "vision_onnx": vis_meta,
        "text_onnx": txt_meta,
        "total_int8_mb": round(vis_meta["int8"]["size_mb"] + txt_meta["int8"]["size_mb"], 2),
        "avg_image_int8_ms": round(img_ms, 1),
        "fp32_vs_int8_cosine_parity": {
            "image_mean_cosine": round(img_cos_parity, 5),
            "text_mean_cosine": round(txt_cos_parity, 5),
        },
        "int8_eval": eval_res,
    }


def main() -> None:
    meta = json.loads(DATASET_META.read_text(encoding="utf-8"))
    bench = json.loads(BENCHMARK_JSON.read_text(encoding="utf-8"))
    images = []
    for item in meta["images"]:
        with Image.open(IMAGES_DIR / item["filename"]) as im:
            images.append((item["id"], im.convert("RGB")))

    a2 = run_a2_onnx(images, bench)
    a1 = run_a1_onnx(images, bench)

    out = {
        "onnx_version": onnx.__version__,
        "onnxruntime_version": ort.__version__,
        "A1_siglip2_int8": a1,
        "A2_mclip_int8": a2,
    }
    ONNX_EVAL_JSON.write_text(json.dumps(out, indent=2, ensure_ascii=False), encoding="utf-8")

    print("\n=== ONNX INT8 SUMMARY ===")
    for k in ("A1_siglip2_int8", "A2_mclip_int8"):
        r = out[k]
        ev = r["int8_eval"]
        print(
            f"{k:18s} | Vision={r['vision_onnx']['int8']['size_mb']:.1f}MB Text={r['text_onnx']['int8']['size_mb']:.1f}MB "
            f"Total={r['total_int8_mb']:.1f}MB | EN R@1={ev['en_retrieval']['recall@1']:.2f} FA R@1={ev['fa_retrieval']['recall@1']:.2f} "
            f"FA R@5={ev['fa_retrieval']['recall@5']:.2f} | Parity(img/txt)={r['fp32_vs_int8_cosine_parity']['image_mean_cosine']:.4f}/"
            f"{r['fp32_vs_int8_cosine_parity']['text_mean_cosine']:.4f} | FA Lat={ev['latency_ms']['fa_end_to_end_ms']:.0f}ms"
        )


if __name__ == "__main__":
    main()
