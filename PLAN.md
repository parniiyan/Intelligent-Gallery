# Project Plan — Intelligent Multilingual Image Search Gallery

## 1. Locked Architecture (Approved ADRs)
- **App Stack & Target ([ADR-001](decisions/001-app-stack-and-target-device.md)):** Native Android with **Kotlin + Jetpack Compose** (Material 3, native RTL for Persian), `minSdk 26` (Android 8.0), `targetSdk 35`, `arm64-v8a` ABI only, **3 GB RAM target** *(validated empirically on physical hardware)*.
- **Execution Architecture ([ADR-002](decisions/002-execution-architecture.md)):** **Hybrid** — gallery embeddings, auto-captions, and dominant colors are pre-computed offline in Python; live English/Persian text queries and uploaded image queries run **100% on-device** via **ONNX Runtime Android** (+ Google ML Kit on-device Persian→English translation if Approach B wins evaluation).
- **APK & Model Packaging ([ADR-003](decisions/003-apk-size-and-model-packaging.md)):** **Thin APK** (target **20–30 MB**, not a hard guarantee — measured in M4 and M8) using R8 shrinking, `arm64-v8a` only, WebP gallery images, and pre-computed FP16 embeddings. Quantized ONNX query encoders are downloaded once on first launch from GitHub Releases with atomic install and SHA-256 verification.
- **Model Selection (Open until `ADR-004`):** Candidate models remain open until Milestone 3 empirical evaluation. Final selection balances retrieval quality, Persian–English parity, Android latency, peak memory, model size, quantization degradation (FP32 vs. INT8), ONNX operator support, and verified **license/redistribution permissions** (including tokenizer & exported weights for academic use and GitHub Releases).
- **Build, Signing & Distribution:** Local Gradle wrapper + free GitHub Actions CI. Release keystore and passwords live strictly in **GitHub Actions Secrets** (never committed to Git); debug and release signing are separate; APK signatures are verified before publishing to GitHub Releases with direct link + QR code.

---

## 2. Repository Structure
```text
├── decisions/           # Architectural Decision Records (ADR-001..004)
├── dataset/             # Curated 60 WebP images + metadata.json
├── pipeline/            # Python scripts: licensed sourcing, WebP/color prep, captioning, ONNX export & parity vectors
├── eval/                # Paired FA/EN retrieval + no-match benchmark, eval script, EXPERIMENTS.md, caption_evaluation.md
├── android/             # Native Kotlin + Jetpack Compose Android app
├── docs/                # INSTALL.md (APK link + QR), REPORT_NOTES.md (academic report & presentation support)
├── .github/workflows/   # Free CI workflow for tests, signed release APK builds, and signature verification
├── SOURCES.md           # Auto-generated dataset attribution, licenses, retrieval dates & modifications
├── PLAN.md              # This document
└── TASKS.md             # 8-milestone granular implementation checklist
```

---

## 3. Data Flow & Technical Guarantees

### A. Offline Build/Index Pipeline (`pipeline/`)
```text
Verified Open-License Sources (prioritizing Wikimedia Commons CC0 / PD / CC-BY / CC-BY-SA)
   │  (fetch_dataset.py — excludes any unclear redistribution terms)
   ▼
60+ Curated Images (6+ categories) ──► SOURCES.md (URL, platform, author, license, attribution, date, modifications)
   │  (preprocess.py)
   ▼
WebP Images (<=1280px) + Dimensions + Dominant Color (k-means HSV/RGB)
   │  (generate_captions.py — exact checkpoint, version & license logged)
   ▼
Auto-Captions ──► eval/caption_evaluation.md (caption vs. actual content log)
   │  (export_onnx_and_index.py — winning model from ADR-004)
   ▼
├── android/app/src/main/assets/gallery_metadata.json  (IDs, categories, colors, captions, licensing metadata)
├── android/app/src/main/assets/embeddings.fp16.bin    (60 x D FP16 L2-normalized image embeddings)
├── eval/reference_parity/                             (Reference inputs, tensors, embeddings & cosine scores for Kotlin parity tests)
└── release-models/ (quantized ONNX + tokenizer + versioned manifest.json with version, filename, size, SHA-256 → GitHub Releases)
```

### B. On-Device Runtime Flow (`android/`)
```text
First Launch / Update: ModelDownloadManager checks versioned manifest
   ├─ Check available storage ─► Download to temp file (supports resume/retry)
   ├─ Verify SHA-256 checksum ─► Reject corrupted files; keep old valid model until replacement succeeds
   └─ Atomic promote ─► Load verified ONNX Runtime Android session

Text Query (FA or EN)                             Image Query (Photo Picker / "Find Similar")
   │                                                 │
   ▼                                                 ▼
[If Approach B & FA: ML Kit FA→EN + fallback UI]  Model-Specific Image Preprocessing (exact match to Python)
   │                                                 │
   ▼                                                 ▼
Model-Specific Tokenizer ─► ONNX Text Encoder     Same Winning ONNX Image Encoder (shared vector space)
   │                                                 │
   └──────────────► L2-Normalized Query Vector ◄─────┘
                           │
                           ▼
             Cosine Similarity vs. Pre-computed Gallery Matrix
             (Displayed as "Similarity: 0.82", never as confidence %)
                           │
                           ▼
     Benchmark-Calibrated No-Match Threshold + Filters (Category, Color, Min Score)
        + Sort (Similarity / Size / Resolution) + Top-K Slice
                           │
                           ▼
          Ranked Grid Results (or Graceful Low/No-Match State)
                           │
                           ▼
             Persist Query to Room Search History
```

### C. Critical Cross-Cutting Contracts
1. **Model-Specific Preprocessing & Parity:** Each candidate model defines its exact resize/interpolation, center-crop/aspect-ratio, RGB conversion, mean/std normalization, and tokenization/padding/truncation config. Python and Kotlin implementations are verified against saved reference tensors, embeddings, and cosine similarity scores before model acceptance.
2. **Image-to-Image Compatibility:** Gallery embeddings (`embeddings.fp16.bin`) and live uploaded query images use the **exact same image encoder**, equivalent preprocessing, and L2-normalized shared embedding space. Image-to-image retrieval is tested independently against manually verified relevant images.
3. **ONNX Operator & Runtime Verification:** Export all candidate models to ONNX, inspect required operators against the exact `onnxruntime-android` package/version, and validate real inference on Android hardware. Only investigate reduced/custom runtimes if APK size makes it necessary.
4. **Storage & Footprint Accounting:** Track five separate metrics (measured in M4 and M8): **APK download size**, **installed app size**, **model storage**, **dataset storage**, and **additional storage** (ML Kit translation pack if used, cache, history).
5. **Similarity Presentation:** Display raw cosine similarity as `Similarity: 0.XX` (not calibrated confidence `%`). Derive the default no-match threshold empirically from the benchmark.

---

## 4. Functional Requirements Mapping

| # | Requirement | Implementation | Milestone |
| :-: | :--- | :--- | :-: |
| 1 | Installable Android App (APK link/QR) | Native Kotlin/Compose APK (target 20–30 MB), R8, `arm64-v8a`, signed via CI Secrets, GitHub Releases + QR | M4, M8 |
| 2 | Image Gallery (50+ grid, thumbnails, full-size) | 60 WebP images in `assets/`, Coil thumbnail grid, full-size viewer | M1, M4 |
| 3 | Text-to-Image Search (consecutive queries) | On-device ONNX text encoder + cosine similarity search bar | M5, M6 |
| 4 | Ranked Results (scores, Top-K, no-match) | `Similarity: 0.XX` badges, configurable Top-K (5–50), benchmark-calibrated no-match state | M5, M6 |
| 5 | Advanced Filters & Sorting | Category chips, dominant color swatches, min similarity slider, sort by similarity/size/dimensions | M5 |
| 6 | Image Details View | Full image, filename, category, dimensions, dominant color, auto-caption, source URL, license & attribution | M2, M4 |
| 7 | Search History | Room DB storing recent queries, tap to re-run, clear-all action | M5 |
| 8 | Image-to-Image Search | Android Photo Picker + "Find Similar" using same ONNX image encoder & parity-tested preprocessing | M7 |
| 9 | Automatic Image Captioning + Log | Offline open-source captioner (version/license logged) + `eval/caption_evaluation.md` | M2 |
| 10 | Multilingual Search (FA & EN) + Benchmark | `eval/queries_fa_en.json` (retrieval + no-match groups), `eval/EXPERIMENTS.md`, winning approach shipped | M3, M6 |

---

## 5. Evaluation Benchmark & Reproducibility (`eval/`)

### A. Ground-Truth Dataset (`eval/queries_fa_en.json`)
Split into two distinct evaluation groups (paused for manual review before finalizing):
1. **Retrieval Queries (~20–25 paired FA/EN queries with ≥1 relevant image):**
   - Metrics: `Recall@1`, `Recall@5`, `Recall@10`, `MRR` — reported for **EN**, **FA**, and **FA–EN performance gap**.
2. **No-Match Queries (~5–8 paired FA/EN queries with 0 relevant images in the dataset):**
   - Metrics (reported separately from Recall@K): **no-match detection rate**, **false-positive retrieval rate**, and **threshold effectiveness** (used to calibrate the app's default no-match threshold).

**Ground-Truth Annotation Rules:**
1. Relevance is determined strictly by actual image content and query meaning.
2. Identical ground truth is used across every candidate model.
3. Ambiguous queries are explicitly flagged and documented.
4. Paired Persian and English queries must carry equivalent intended meanings.
5. All relevant image IDs are manually reviewed before locking the benchmark.

### B. Compared Approaches (Minimum 2)
- **Approach A — Native Multilingual Vision-Language Encoder** (e.g., `SigLIP2` / multilingual CLIP candidate — exact checkpoint & license verified before selection).
- **Approach B — Persian→English Translation + English Vision-Language Encoder** (evaluates end-to-end translation quality + translation latency + retrieval accuracy, plus ML Kit Persian pack storage ~30 MB and offline-unavailability fallback).
- **Quantization Check:** Measure FP32 vs. FP16/INT8 retrieval delta on the candidate(s) and document in `eval/EXPERIMENTS.md`.

### C. Reproducibility (`eval/EXPERIMENTS.md`) & Physical Device Testing
- `eval/EXPERIMENTS.md` records for every run: exact model checkpoint/version, license, dataset version/count, exact preprocessing config, quantization format, ONNX Runtime version, hardware/software versions, benchmark config, results (accuracy, latency, memory, model size), and known failure cases.
- **Physical Android Device Validation (M6–M8):** Measure cold & warm text latency, image latency, end-to-end latency, peak memory, model load time, first-launch download time, and repeated-search stability to empirically validate the 3 GB RAM target.

---

## 6. Quality & Workflow Standards
- **TDD:** Core Kotlin logic (cosine similarity, Top-K ranking, benchmark-calibrated threshold handling, filtering, sorting, search history, model download verification, image preprocessing parity) is developed test-first with focused unit/integration tests.
- **Git:** Small atomic commits (~50–100 lines of hand-written code target) keeping builds green on `main`.
- **Checkpoints:** Pause after each of the 8 milestones with a concise review brief (what changed, exact test steps, expected result).
