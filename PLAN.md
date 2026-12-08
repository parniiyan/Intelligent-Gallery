# Project Plan — Intelligent Multilingual Image Search Gallery

## 1. Locked Architecture (Approved ADRs)
- **App Stack & Target ([ADR-001](decisions/001-app-stack-and-target-device.md)):** Native Android with **Kotlin + Jetpack Compose** (Material 3, native RTL for Persian), `minSdk 26` (Android 8.0), `targetSdk 35`, `arm64-v8a` ABI only, 3 GB RAM floor.
- **Execution Architecture ([ADR-002](decisions/002-execution-architecture.md)):** **Hybrid** — gallery embeddings, auto-captions, and dominant colors are pre-computed offline in Python; live English/Persian text queries and uploaded image queries run **100% on-device** via **ONNX Runtime Mobile** (+ Google ML Kit on-device Persian→English translation if the translate+CLIP pipeline wins evaluation).
- **APK & Model Packaging ([ADR-003](decisions/003-apk-size-and-model-packaging.md)):** **Thin APK (~20–30 MB)** built with R8 shrinking, `arm64-v8a` only, WebP gallery images, and pre-computed FP16 embeddings. Quantized INT8 ONNX query encoders are downloaded once on first launch from GitHub Releases / Hugging Face CDN with progress UI and SHA-256 verification.
- **Model Selection (Pending `ADR-004`):** Locked empirically in Milestone 3 after benchmarking at least two multilingual approaches on our Persian/English evaluation set.
- **Build & Distribution:** Local Gradle wrapper + free GitHub Actions CI builds signed/installable release APKs published to GitHub Releases with a direct download link and scannable QR code.

---

## 2. Repository Structure
```text
├── decisions/           # Architectural Decision Records (ADR-001..004)
├── dataset/             # Curated 60 WebP/JPG images + metadata.json
├── pipeline/            # Python scripts: sourcing, WebP/color prep, captioning, ONNX export & embedding index
├── eval/                # Paired FA/EN ground-truth benchmark, eval script, caption comparison, results logs
├── android/             # Native Kotlin + Jetpack Compose Android app
├── docs/                # INSTALL.md (APK link + QR), REPORT_NOTES.md (academic report & presentation support)
├── .github/workflows/   # Free CI workflow to test and build release APK
├── SOURCES.md           # Auto-generated dataset attribution, URLs, authors, and licenses
├── PLAN.md              # This document
└── TASKS.md             # 8-milestone granular implementation checklist
```

---

## 3. Data Flow

### A. Offline Build/Index Pipeline (`pipeline/`)
```text
Open-License Sources (Wikimedia Commons / Pexels / Unsplash)
   │  (fetch_dataset.py)
   ▼
60+ Curated Images (6+ categories) ──► SOURCES.md (URL, author, license)
   │  (preprocess.py)
   ▼
WebP Images (<=1280px, ~120–180 KB) + Dimensions + Dominant Color (k-means HSV/RGB)
   │  (generate_captions.py — open-source VLM/captioner)
   ▼
Auto-Captions ──► eval/caption_evaluation.md (caption vs. actual content log)
   │  (export_onnx_and_index.py — winning model from ADR-004)
   ▼
├── android/app/src/main/assets/gallery_metadata.json  (IDs, categories, colors, captions, sources)
├── android/app/src/main/assets/embeddings.fp16.bin    (60 x D FP16 L2-normalized vectors, ~60–100 KB)
└── release-models/ (quantized INT8 text/vision ONNX + tokenizer + sha256 manifest → GitHub Releases)
```

### B. On-Device Runtime Flow (`android/`)
```text
First Launch: Check internal storage for ONNX models
   ├─ Missing ─► Download from GitHub Releases (progress bar + SHA-256 verify)
   └─ Ready   ─► Load ONNX sessions lazily

Text Query (FA or EN)                       Image Query (Photo Picker / "Find Similar")
   │                                           │
   ▼                                           ▼
[If Approach B & FA detected: ML Kit FA→EN]  Resize + Center-Crop + Normalize (224x224)
   │                                           │
   ▼                                           ▼
Tokenizer ─► ONNX Text Encoder (INT8)       ONNX Vision Encoder (INT8)
   │                                           │
   └──────────────► L2-Normalized Query Vector ◄┘
                           │
                           ▼
             Cosine Similarity vs. Pre-computed Gallery Matrix
                           │
                           ▼
     Apply Filters (Category, Dominant Color, Min Threshold)
        + Sort (Similarity / Size / Resolution) + Top-K Slice
                           │
                           ▼
          Ranked Grid Results (or Graceful Low/No-Match State)
                           │
                           ▼
             Persist Query to Room Search History
```

---

## 4. Functional Requirements Mapping

| # | Requirement | Implementation | Milestone |
| :-: | :--- | :--- | :-: |
| 1 | Installable Android App (APK link/QR) | Native Kotlin/Compose APK (~20–30 MB), R8, `arm64-v8a`, GitHub Releases + QR code | M4, M8 |
| 2 | Image Gallery (50+ grid, thumbnails, full-size) | 60 WebP images in `assets/`, Coil thumbnail grid, full-size viewer | M1, M4 |
| 3 | Text-to-Image Search (consecutive queries) | On-device ONNX text encoder + cosine similarity search bar | M5, M6 |
| 4 | Ranked Results (scores, Top-K, no-match) | Similarity % badges, configurable Top-K (5–50), threshold empty state | M5, M6 |
| 5 | Advanced Filters & Sorting | Category chips, dominant color swatches, min similarity slider, sort by similarity/size/dimensions | M5 |
| 6 | Image Details View | Full image, filename, category, dimensions, dominant color, auto-caption, source URL, license | M2, M4 |
| 7 | Search History | Room DB storing recent queries, tap to re-run, clear-all action | M5 |
| 8 | Image-to-Image Search | Android Photo Picker + "Find Similar" action using ONNX vision encoder | M7 |
| 9 | Automatic Image Captioning + Log | Offline open-source captioner stored in metadata + `eval/caption_evaluation.md` | M2 |
| 10 | Multilingual Search (FA & EN) + Benchmark | `eval/queries_fa_en.json` (25–30 pairs), 2+ approach comparison, winning approach shipped | M3, M6 |

---

## 5. Evaluation Benchmark Design (`eval/`)
1. **Ground-Truth Dataset (`eval/queries_fa_en.json`):**
   - **25–30 paired Persian & English queries** covering objects, colors, activities, environments, and multi-concept scenes, each mapped to expected relevant image IDs in our 60-image gallery.
   - Submitted for user review before locking evaluation results.
2. **Compared Approaches (Minimum 2):**
   - **Approach A — Native Multilingual Vision-Language Encoder:** e.g., `google/siglip2-base-patch16-224` (or `M-CLIP` / multilingual CLIP) handling Persian and English natively without translation.
   - **Approach B — Persian→English Translation + Lightweight English Encoder:** Persian queries translated to English (matching on-device ML Kit / MarianMT quality) + `MobileCLIP2-S0` (or `CLIP ViT-B/32`).
   - *(Optional third data point: INT8 quantized vs. FP32 accuracy delta for the winning model.)*
3. **Logged Metrics (`eval/results.md`):**
   - **Retrieval quality:** `Recall@1`, `Recall@5`, `Recall@10`, `MRR` (separately for EN, FA, and FA-EN parity gap).
   - **Efficiency:** Query latency (ms), ONNX INT8 model disk size (MB), estimated mobile RAM footprint.
   - **Qualitative analysis:** Best matches, systematic failure cases (e.g., Persian idioms, cultural terms, color ambiguity), and architecture trade-off notes for the academic report.
4. **Caption Quality Log (`eval/caption_evaluation.md`):**
   - Side-by-side table of generated caption vs. actual image content across sampled categories, noting accuracy, omissions, and hallucinations.

---

## 6. Quality & Workflow Standards
- **TDD:** Core Kotlin logic (cosine similarity, Top-K ranking, threshold handling, filtering, sorting, search history repository, image preprocessing) is developed test-first with focused unit/integration tests.
- **Git:** Small atomic commits (~50–100 lines of hand-written code target) keeping builds green on `main`.
- **Checkpoints:** Pause after each of the 8 milestones with a concise review brief (what changed, exact test steps, expected result).
