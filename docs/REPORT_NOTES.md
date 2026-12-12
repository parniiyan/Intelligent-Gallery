# Academic Report & Presentation Notes — Lumina Gallery

> Concise, evidence-backed reference for the 3–5 page multimedia AI project report and presentation.  
> **App Name:** Lumina Gallery · **Author:** Parniyan Arif · **Platform:** Android (`minSdk 26`, `targetSdk 35`, `arm64-v8a`)

---

## 1. System Architecture & Engineering Trade-Offs (ADRs)
- **ADR-001 (Native Kotlin + Jetpack Compose, `minSdk 26`, `arm64-v8a`):** Chosen over Flutter and React Native for smallest runtime overhead, direct JNI bindings to ONNX Runtime without bridge latency, and native Persian RTL layout support.
- **ADR-002 (Hybrid Execution: Offline Indexing + On-Device Query Inference):** Pre-computing gallery visual/caption embeddings (`200 KB` FP16 for 100 photos) and open-vocabulary concept vectors (`165 KB`) offline eliminates heavy phone indexing, while on-device ONNX Runtime query inference guarantees **100% offline** demos with zero API cold-start or rate-limit failures on a \$0 budget.
- **ADR-003 (Thin APK + Optional Verified First-Launch Model Download):** Keeps the APK lightweight by hosting the `214.75 MB` quantized ONNX bundle on GitHub Releases (`models-v1.0.0`), installed atomically with free-space checks, HTTP `Range` resume, and SHA-256 verification. The download is optional/dismissible so browsing, multi-select filtering, sorting, keyword search, and Find Similar work offline immediately.
- **ADR-004 (Option A2 — Native Multilingual DistilBERT-CLIP INT8):** Selected empirically over SigLIP 2 Base and Translate+CLIP after discovering severe INT8 vision quantization degradation in SigLIP 2 and severe MT corpus bias in Translate+CLIP.

---

## 2. Dataset Curation, Licensing, Dynamic Categories & Auto-Captioning
- **Dataset (`dataset/metadata.json` v2.0.0, `SOURCES.md`):** **100 verified Wikimedia Commons photographs** (`12.42 MB` total WebP, `<=1024px`, `quality=80`), strictly filtered through an open-redistribution license whitelist (`CC0`, `Public Domain`, `CC BY 2.0/3.0/4.0`, `CC BY-SA 2.0/3.0/4.0`) with full URL, author, license, attribution, retrieval date, and modification provenance.
- **Dynamic Content-Driven Categorization & Unified Captioning (`ConceptTagger`, `165 KB` FP16):**
  - Replaced hardcoded developer category buckets with an **open-vocabulary 165-concept CLIP bank** (35 broad themes, 110 subjects, 20 settings), automatically discovering **32 emergent multi-category labels** across the 100 photos and composing clean, deduplicated captions in `< 2 ms` offline.
  - Newly added user device photos (`+` FAB) use the **exact same `vision_int8.onnx` + `ConceptTagger`** pipeline to automatically assign multi-categories, compose a caption, extract 17-color perceptual dominant color, and persist visual + caption embeddings locally.
- **Caption Quality Audit (`eval/caption_evaluation.md`):** Evaluated offline `Salesforce/blip-image-captioning-base` (commit `82a37760`, `BSD-3-Clause`) vs. open-vocabulary CLIP tagging across 10 visually inspected images, documenting BLIP token glitches (`"Two gis in a zoo"` for giraffes), beam-search repetition, and prior-driven hallucinations.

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
3. **Dual-Index Semantic Fusion + 2-Prompt Ensembling + Relative Margin Filtering:**
   - Averaging the raw query (`0.45`) with a language-aware CLIP template (`"a photo of <q>"` / `"عکس <q>"`, `0.55`) + a high-confidence caption boost (`0.08 × max(0, capSim - 0.75)`) raised Persian `R@1` on the **100-photo gallery** from `0.917 → 1.000` (`MRR = 1.000`).
   - Relative Top-1 margin filtering (`0.025` single-word, `0.038` multi-word, default floor `0.248`) removes unrelated tail noise while cleanly rejecting no-match queries (`فضانورد در فضا` `0.242`, `astronaut in space` `0.235`).
4. **CLIP Modality Gap & Score Interpretation:** Raw cosine similarity is displayed (never as calibrated `%` confidence). Due to the CLIP Modality Gap, strong text–image matches score **`0.25–0.40`** while strong image–image matches score **`0.58–0.95`** (independent image-to-image threshold `0.58`, calibrated from `3,540` gallery pairs).

---

## 4. Physical Android Device Measurements
Measured on physical `arm64-v8a` Android hardware (`onnxruntime-android:1.20.0`, `v1.0.0` model bundle):
- **Text Model Cold Load:** `2010 ms` (one-time per session)
- **Cold Text Inference:** **`29 ms`** · **Warm Text Inference:** **`24 ms`** (~`48 ms` for 2-prompt ensemble)
- **End-to-End Text Search:** **`61 ms`**
- **Observed Heap Usage (JVM + Native):** **`397.8 MB`** (well within 3 GB RAM target)
- **Model Bundle Storage (Verified SHA-256):** **`214.75 MB`**
- **Bundled Dataset Assets (100 WebP + FP16 visual/caption/concept indexes):** **`12.8 MB`**

---

## 5. Documented Limitations & Future Work
- **APK Size vs. Target:** Full `onnxruntime-android` (`~18 MB` native `.so`) + 100 bundled WebP photos (`12.42 MB`) puts the APK above the initial 20–30 MB target; a custom reduced ORT build or lazy gallery image streaming could trim ~15–20 MB further.
- **Small Evaluation Sample:** The 30-query benchmark and 16-query held-out split provide clear comparative signals, but larger benchmarks (>500 images) would tighten threshold confidence intervals.
- **Generic Persian Pose/Action Phrases:** Lightweight DistilBERT-CLIP excels on concrete objects/scenes (`FA R@1 = 1.00` on benchmark) but scores lower on abstract/generic Persian phrases without exact visual matches (e.g., `"مرد ایستاده"` `0.242`, mitigated via the 1-tap `"Show Closest"` fallback). Upgrading text-to-image to FP16-gallery + INT8-text **SigLIP 2 Base** is a strong future extension.
