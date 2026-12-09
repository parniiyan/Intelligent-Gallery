# Academic Report & Presentation Notes

> Concise, evidence-backed reference for the 3–5 page multimedia AI project report and presentation.

---

## 1. System Architecture & Engineering Trade-Offs (ADRs)
- **ADR-001 (Native Kotlin + Jetpack Compose, `minSdk 26`, `arm64-v8a`):** Chosen over Flutter and React Native for smallest runtime overhead, direct JNI bindings to ONNX Runtime without bridge latency, and native Persian RTL layout support.
- **ADR-002 (Hybrid Execution: Offline Indexing + On-Device Query Inference):** Pre-computing captions, dominant colors, and 60×512 gallery embeddings (`61.4 KB` FP16) offline eliminates heavy phone indexing/captioning, while on-device ONNX Runtime query inference guarantees 100% offline demos with zero API cold-start or rate-limit failures on a \$0 budget.
- **ADR-003 (Thin APK + Optional Verified First-Launch Model Download):** Keeps the APK lightweight by hosting the `214.75 MB` quantized ONNX bundle on GitHub Releases (`models-v1.0.0`), installed atomically with free-space checks, HTTP `Range` resume, and SHA-256 verification.
- **ADR-004 (Option A2 — Native Multilingual DistilBERT-CLIP INT8):** Selected empirically over SigLIP 2 Base and Translate+CLIP after discovering severe INT8 vision quantization degradation in SigLIP 2 and severe MT corpus bias in Translate+CLIP.

---

## 2. Dataset Curation, Licensing & Auto-Captioning
- **Dataset (`dataset/metadata.json`, `SOURCES.md`):** 60 Wikimedia Commons photographs across 6 balanced categories (`nature`, `animals`, `architecture`, `food`, `sports`, `art` — 10 each, 5 sub-themes/category), strictly filtered through an open-redistribution license whitelist (`CC0`, `Public Domain`, `CC BY 2.0/3.0/4.0`, `CC BY-SA 2.0/3.0/4.0`). Resized to `<=1024px` WebP (`6.96 MB` total, avg `118.8 KB/img`) with HSV dominant color extraction and multi-category support.
- **Auto-Captioning (`eval/caption_evaluation.md`):** Generated offline with `Salesforce/blip-image-captioning-base` (commit `82a37760`, `BSD-3-Clause`, avg `2976 ms/img` CPU). Visual audit of 10 sampled images documented real BLIP failure modes:
  1. Subword truncation glitch (`img_014`: *"Two gis in a zoo"* for two giraffes).
  2. Beam-search phrase repetition (`img_031`: *"plates of food and plates of food"*).
  3. Prior-driven hallucination (`img_011`: hallucinated *"table"* under an indoor cat portrait).
  4. Coarse dish descriptions (`img_031` omits pizza/cake).
  - **Takeaway:** Auto-captions are valuable metadata in Image Details, but dense CLIP visual embeddings are essential for accurate retrieval.

---

## 3. Multilingual Model Comparison & Key Empirical Findings (`eval/EXPERIMENTS.md`)
Evaluated on our locked 30-query paired FA/EN benchmark (`eval/queries_fa_en.json`: 24 retrieval + 6 no-match):

| Approach | Precision | EN R@1 | FA R@1 | FA R@5 | FA MRR | INT8 Parity (Img / Txt) | Bundle Size | Desktop FA Latency |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **A1. SigLIP 2 Base** (`Apache-2.0`) | FP32 | `1.000` | `0.958` | `1.000` | `0.979` | — | — | `136 ms` |
| **A1. SigLIP 2 Base** (`Apache-2.0`) | **INT8** | `0.917` | **`0.750`** | `0.958` | `0.840` | **`0.760`** *(severe drift)* / `0.974` | `364.5 MB` | `98 ms` |
| **A2. Multilingual DistilBERT-CLIP** (`Apache-2.0 + MIT`) | FP32 | `0.958` | `0.875` | `1.000` | `0.938` | — | — | `20 ms` |
| **A2. Multilingual DistilBERT-CLIP** (`Apache-2.0 + MIT`) | **INT8** | **`1.000`** | **`0.917`** | **`1.000`** | **`0.958`** | **`0.976` / `0.997`** *(near-lossless)* | **`214.75 MB`** | **`12 ms`** |
| **B. Translate (`opus-mt-mul-en`) + CLIP** | FP32 | `1.000` | **`0.292`** | `0.458` | `0.394` | — | — | `1406 ms` |

### Key Analytical Takeaways for the Report
1. **Desktop FP32 ≠ Mobile INT8 Winner:** SigLIP 2 led in FP32 (`FA R@1 = 0.958`), but dynamic QUInt8 quantization degraded its vision tower (`0.760` cosine parity), dropping Persian R@1 by **-20.8%**. DistilBERT-CLIP INT8 remained near-lossless (`0.976`/`0.997`) and outperformed SigLIP 2 INT8 by **+16.7% FA R@1** while being **41% smaller** and **8.2× faster**.
2. **Translation Error Propagation (Approach B):** `opus-mt-mul-en` exhibited severe religious-corpus bias on Persian phrases (e.g., `آبشار روی صخره‌ها` → *"And the waters prevailed upon the rock face"*), collapsing Persian retrieval to `R@1 = 0.292` and adding `1345 ms` latency.
3. **Cross-Modal Alignment Provenance:** `clip-ViT-B-32-multilingual-v1` is explicitly distilled onto `openai/clip-vit-base-patch32`, confirmed empirically by a **`+0.1485`** matched vs. mismatched caption–image cosine margin (`0.3063` vs. `0.1578`) and `0.767` exact 1-of-60 caption→image R@1.
4. **Untuned Held-Out Threshold Validation (`eval/heldout_fa_en.json`, `n=16`):** The benchmark-calibrated threshold (`0.2664`) achieved **100% no-match rejection** (0% FP on both EN & FA) and `100%` FA R@1, with a small-sample caveat documented.
5. **CLIP Modality Gap & Score Interpretation:** Raw cosine similarity is displayed as `Similarity: 0.XX` (never as calibrated `%` confidence). Due to the CLIP Modality Gap, strong text–image matches score `0.24–0.38` while strong image–image matches score `0.58–0.95` (independent image-to-image threshold `0.58`, calibrated from `3,540` gallery pairs). Short 1–2 word EN/FA queries use CLIP prompt templating (`"a photo of a <q>"` / `"عکس یک <q>"`) and a forgiving runtime default (`0.235`) to handle casual queries (`"dog"`, `"سگ"`, `"فرش"`, `"a man standing"`).

---

## 4. Physical Android Device Measurements
Measured on physical `arm64-v8a` Android hardware (`onnxruntime-android:1.20.0`, `v1.0.0` model bundle):
- **Text Model Cold Load:** `2010 ms` (one-time per session)
- **Cold Text Inference:** **`29 ms`** · **Warm Text Inference:** **`24 ms`**
- **End-to-End Text Search (tokenize + ONNX + cosine + rank + filter):** **`61 ms`**
- **Observed Heap Usage (JVM + Native):** **`397.8 MB`** (well within 3 GB RAM target)
- **Model Bundle Storage (Verified SHA-256):** **`214.75 MB`**
- **Debug APK Size (Unminified + ORT):** **`43.81 MB`** (vs. `25.08 MB` M4 baseline before adding ONNX Runtime)

---

## 5. Documented Limitations & Future Work
- **APK Size vs. Target:** Full `onnxruntime-android` adds ~18 MB native `.so` overhead to guarantee all opset-17 quantized operators run reliably; a custom reduced ORT build could trim ~8–10 MB further.
- **Small Evaluation Sample:** The 60-image gallery and 16-query held-out split provide clear qualitative and comparative signals, but threshold calibration would benefit from a larger (>500 image) benchmark.
- **On-Device Captioning for User-Added Photos:** Because BLIP-base (~990 MB) is too heavy for 3 GB phones, user-added device photos use lightweight zero-shot CLIP neighbor-assisted multi-category & caption tagging rather than generative VLM captioning.
- **Persian Idioms & Rare Entities:** DistilBERT multilingual occasionally ranks visually adjacent scenes #1 and exact match #2 on nuanced Persian descriptions (`FA R@1 = 0.917`, `FA R@5 = 1.000`).
