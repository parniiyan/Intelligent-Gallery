# ADR-002: Execution Architecture (Local vs. API vs. Hybrid)

- **Status:** Approved — **Option A (Hybrid: Pre-computed Gallery Index + On-Device Query Inference)**
- **Selection:** Pick **one** option.

## Context
The curated gallery (50+ images) is known ahead of time, while user queries (Persian & English text, uploaded images) are live. We must stay strictly \$0 and compare at least two multilingual approaches (e.g., native multilingual encoder vs. Persian→English translation + English CLIP) in `eval/` before shipping the winner.

## Options Comparison

| Option | Est. APK Size* | Total On-Device Storage | Offline Capability | Latency / RAM Impact | Key Side Effects & Risks |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **A. Hybrid: Pre-computed Gallery Index + On-Device Query Inference** *(Gallery embeddings, captions, & dominant colors computed offline in Python; live text/image queries encoded on-device via ONNX Runtime Mobile + optional ML Kit translate)* | **~20–30 MB** *(with ADR-003 Opt A)* | **~120–210 MB** *(MobileCLIP2-S0 INT8 + ML Kit)* or **~300–600 MB** *(if SigLIP 2 wins)* | **100% offline** after one-time model download | ~100–300 ms/query; ~250–500 MB peak RAM (MobileCLIP) or ~600–900 MB (SigLIP 2) | Slight accuracy drop from INT8 quantization; heavier multilingual models (SigLIP 2) may be tight on 3 GB RAM phones (resolved via `eval/` trade-off check). |
| **B. Hybrid: Pre-computed Gallery Index + Free Remote API** *(Pre-computed gallery index in app; live queries sent to a free Hugging Face Space / Gradio API running full FP32/FP16 model)* | **~12–18 MB** | **~25–40 MB** | **Online required** for search *(browsing/filters/details work offline)* | ~400–1500 ms warm; **20–60s cold start** if Space sleeps; <120 MB RAM | **Demo risk:** free HF Spaces sleep after inactivity, enforce rate limits, and can be blocked/slow on university or filtered networks. |
| **C. Fully On-Device Everything** *(On-device gallery embedding + on-device captioning model + on-device query inference)* | **~25–35 MB** *(thin)* or **600 MB+** *(bundled)* | **~700 MB–1.6 GB** | **100% offline** after download | Multi-second captioning; 1.5–3+ GB peak RAM | High OOM crash risk on mid-range Android phones; slow first-launch indexing; unnecessary work since the 50+ gallery images are static. |

*\*Assumes WebP-compressed 50+ gallery images (~8–12 MB) and pre-computed FP16 embeddings + captions JSON (~200 KB) bundled in the app.*

## Recommendation
**Option A: Hybrid — Pre-computed Gallery Index + On-Device Query Inference.**
Pre-computing captions, dominant colors, and gallery embeddings offline eliminates heavy on-device work, while on-device query inference guarantees fast (~100–300 ms), 100% offline demos with zero API rate limits or cold-start failures.
