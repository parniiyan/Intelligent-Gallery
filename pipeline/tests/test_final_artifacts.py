"""Verification tests for Milestone 3 final artifacts: FP16 index, manifest, alignment, and parity."""

import json
from pathlib import Path
import numpy as np

REPO_ROOT = Path(__file__).resolve().parent.parent.parent


def test_fp16_embeddings_binary_shape_and_unit_norms():
    bin_path = REPO_ROOT / "dataset" / "embeddings.fp16.bin"
    assert bin_path.exists()
    raw = bin_path.read_bytes()
    assert len(raw) == 100 * 512 * 2
    vecs = np.frombuffer(raw, dtype=np.float16).reshape(100, 512).astype(np.float32)
    assert np.all(np.isfinite(vecs))
    norms = np.linalg.norm(vecs, axis=-1)
    assert np.allclose(norms, 1.0, atol=5e-3)


def test_model_manifest_has_sha256_and_expected_bundle_files():
    manifest = json.loads((REPO_ROOT / "pipeline" / "model_manifest.json").read_text(encoding="utf-8"))
    assert manifest["version"] == "1.0.0"
    assert manifest["embedding_dim"] == 512
    assert manifest["provisional_text_threshold"] == 0.2664
    names = {f["filename"] for f in manifest["files"]}
    assert names == {"vision_int8.onnx", "text_int8.onnx", "vocab.txt"}
    for f in manifest["files"]:
        assert f["size_bytes"] > 0
        assert len(f["sha256"]) == 64
    assert 214.0 <= manifest["total_size_mb"] <= 216.0


def test_reference_parity_and_cross_modal_alignment_evidence():
    parity = json.loads(
        (REPO_ROOT / "eval" / "reference_parity" / "parity_vectors.json").read_text(encoding="utf-8")
    )
    assert len(parity["text_parity"]) == 4
    assert len(parity["image_parity"]) == 2
    for tp in parity["text_parity"]:
        assert len(tp["input_ids"]) == len(tp["attention_mask"])
        assert len(tp["top5"]) == 5

    heldout = json.loads((REPO_ROOT / "eval" / "heldout_results.json").read_text(encoding="utf-8"))
    align = heldout["alignment_evidence"]
    assert align["upstream_model_card_mentions_clip_vit_b32"] is True
    assert align["alignment_margin_mean"] > 0.10
