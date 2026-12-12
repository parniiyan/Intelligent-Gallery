# Implementation Tasks & Milestones

> **Progress Key:** `[ ]` Pending · `[/]` In Progress · `[x]` Done · `[-]` Deferred

---

## Phase 1: Planning & Architecture (Current)
- [x] Initialize Git repository with user credentials and remote
- [x] Create & approve ADR-001 (App Stack & Target Device — Option A)
- [x] Create & approve ADR-002 (Execution Architecture — Option A)
- [x] Create & approve ADR-003 (APK Size & Model Packaging — Option A)
- [x] Create and refine `PLAN.md` and `TASKS.md` with review feedback (awaiting final approval before coding)

---

## Milestone 1: Dataset Sourcing, Licensing & Preprocessing Pipeline
- [x] Write automated image-fetching script (`pipeline/fetch_dataset.py`) for 60 verified open-license images across 6 distinct categories (10/category), prioritizing clear redistribution licenses (CC0, Public Domain, CC-BY, CC-BY-SA) and excluding any unclear terms
- [x] Record full provenance per image: original URL, source platform, author/creator, exact license/terms, attribution requirements, retrieval date, modified flag, and exact modifications
- [x] Write preprocessing script (`pipeline/preprocess.py`) to resize/convert images to WebP (<=1024px), record dimensions & file size, and extract dominant color labels/hex
- [x] Auto-generate `SOURCES.md` from verified licensing metadata and validate dataset integrity (60 readable images, 0 missing/unclear licenses, balanced categories)
- [x] **Checkpoint 1 Review**

## Milestone 2: Automatic Image Captioning & Quality Log
- [x] Write offline captioning script (`pipeline/generate_captions.py`) using a free open-source captioning model and log its exact checkpoint, version, and license
- [x] Populate auto-generated captions into `dataset/metadata.json` for all 60 images
- [x] Generate `eval/caption_evaluation.md` comparing generated captions vs. actual image content (accuracy, omissions, hallucinations, failure examples)
- [x] **Checkpoint 2 Review**

## Milestone 3: Multilingual Benchmark, Model Selection (ADR-004) & ONNX Export
- [x] Create `eval/queries_fa_en.json` with documented ground-truth annotation rules, split into **Retrieval Queries** (~20–25 paired FA/EN) and **No-Match Queries** (~5–8 paired FA/EN) *(pause for user review before locking)*
- [x] Document exact model-specific preprocessing configs and verify exact checkpoint licenses & GitHub Releases redistribution rights for all candidate models + tokenizers
- [x] Implement `eval/benchmark.py` comparing Approach A (native multilingual encoder) vs. Approach B (FA→EN translation + English encoder, including end-to-end translation quality & latency), evaluating Retrieval (Recall@1/5/10, MRR, EN/FA gap) and No-Match (false-positive rate, threshold calibration) separately
- [x] Export candidate models to ONNX, verify operator compatibility with `onnxruntime-android`, confirm shared text/image embedding space, and measure FP32 vs. FP16/INT8 quantization degradation
- [x] Record full reproducible runs and failure examples in `eval/EXPERIMENTS.md`
- [x] Create `decisions/004-winning-model-selection.md` balancing quality, FA-EN parity, Android latency/RAM, model size, quantization delta, and licensing; approved Option A2 (`214.75 MB` bundle)
- [x] Verify & document exact cross-modal alignment provenance (`clip-ViT-B-32-multilingual-v1` → `openai/clip-vit-base-patch32`) and evaluate untuned provisional text threshold (`0.2664`) on separate held-out FA/EN set (`eval/heldout_fa_en.json`)
- [x] Generate final quantized ONNX bundle (`214.75 MB`), FP16 gallery embeddings (`dataset/embeddings.fp16.bin`), versioned `manifest.json` (version, filename, size, SHA-256), and reference parity test vectors (`eval/reference_parity/`)
- [x] **Checkpoint 3 Review**

## Milestone 4: Android Project Scaffold, Minimal APK Measurement, Gallery Grid & Details
- [x] Scaffold Native Kotlin + Jetpack Compose project (`android/`, `minSdk 26`, `targetSdk 35`, `arm64-v8a`, Material 3, RTL support)
- [x] Add GitHub Actions CI workflow (`.github/workflows/android.yml`) for unit tests and APK builds (keeping debug signing separate from release signing)
- [x] Bundle WebP gallery images (`6.96 MB`), `gallery_metadata.json`, `embeddings.fp16.bin`, and `model_manifest.json` into Android `assets/`
- [x] Implement Gallery Grid screen (Coil thumbnails, category badges, responsive columns)
- [x] Implement Image Details screen (full-size image, filename, category, dimensions, dominant color, auto-caption, source URL, license & attribution)
- [x] Build minimal installable APK via GitHub Actions CI and measure baseline **APK download size (`25.08 MB` debug unminified)** and **dataset storage (`6.96 MB` WebP + `61.4 KB` FP16 index)**
- [x] **Checkpoint 4 Review**

## Milestone 5: Core Search Engine, Filters, Sorting & Search History (TDD)
- [x] Write unit tests first for cosine similarity ranking, Top-K slicing, benchmark-calibrated no-match threshold, and low/no-match detection (`SearchEngineTest.kt`)
- [x] Write unit tests first for category + dominant color filtering and sorting (similarity, resolution, file size)
- [x] Implement pure Kotlin `EmbeddingIndex` (FP16 decoder) and `SearchEngine` passing all tests
- [x] Implement persistent `SearchHistoryRepository` (save, deduplicate, list recent, tap to re-run, clear) with unit tests (`SearchHistoryRepositoryTest.kt`)
- [x] Wire Filter/Sort bottom sheet, Top-K slider, Min Similarity slider, `Similarity: 0.XX` badges (distinguished from confidence %), graceful no-match state, and Search History UI chips
- [x] **Checkpoint 5 Review**

## Milestone 6: Reliable Model Downloader, On-Device Multilingual Text Search & Device Benchmarks
- [x] Upload verified `214.75 MB` ONNX model bundle (`vision_int8.onnx`, `text_int8.onnx`, `vocab.txt`) + versioned `manifest.json` to GitHub Releases (`models-v1.0.0`)
- [x] Implement `ModelDownloadManager` with tests: free-space check, temp-file download with interrupted-download recovery, SHA-256 verification before activation, atomic promotion, version check, and preserving existing valid model until replacement succeeds (`ModelDownloadManagerTest.kt`)
- [x] Integrate exact `onnxruntime-android` (`1.20.0`) + pure Kotlin WordPiece tokenizer (`vocab.txt`, `WordPieceTokenizerTest.kt`)
- [x] Validate Kotlin WordPiece token IDs against Python reference parity outputs (`eval/reference_parity/`)
- [x] Connect Search Bar to live on-device EN & FA text-to-image search (consecutive queries, RTL input, CLIP prompt templating for 1–2 word EN/FA queries, provisional thresholds `0.2664` / `0.248`, "Show Closest" fallback)
- [x] Run required physical Android device acceptance tests (logged in `eval/EXPERIMENTS.md`: cold `29 ms`, warm `24 ms`, e2e `61 ms`, load `2010 ms`, heap `397.8 MB`, bundle `214.75 MB`, debug APK `43.81 MB`)
- [x] **Checkpoint 6 Review**

## Milestone 7: Image-to-Image Search & Preprocessing Parity
- [x] Implement model-specific Kotlin CLIP image preprocessing (`ClipImagePreprocessor.kt`) matching the offline Python pipeline
- [x] Write unit tests validating Kotlin CLIP CHW normalization & short-query prompt formatting (`ClipImagePreprocessorTest.kt`)
- [x] Integrate the same winning ONNX image encoder (`vision_int8.onnx` via `OnnxVisionEncoder.kt`) for live query embedding extraction (shared 512-dim vector space with gallery embeddings)
- [x] Add Android Photo Picker button in Search Bar and "Find Similar" action on Image Details screen
- [x] Independently calibrate image-to-image rejection threshold (`0.58`, separate from text `0.2664` / `0.248`); physical-device vision latency & RAM logged via Diagnostics dialog
- [x] **Checkpoint 7 Review**

## Milestone 8: Release APK Signing, Footprint Audit, Distribution & Academic Deliverables
- [x] Configure R8 code/resource shrinking and secure release signing via GitHub Actions Secrets (no secrets in Git or CI logs) and verify APK signature with `apksigner verify` before publishing
- [x] Measure and document final **APK download size**, **model storage (`214.75 MB`)**, **dataset storage (`12.78 MB` for 100 WebP + FP16 visual/caption/concept indexes)**, and **additional storage (`<2 MB`)**, explaining the `onnxruntime-android` + 100-photo overhead vs. the 20–30 MB target
- [x] Complete final UX & precision polish: Lumina Gallery branding + custom adaptive icon, 100-photo dataset, 32 dynamic open-vocab categories, 17 perceptual colors, Dual-Index Semantic Fusion + 2-prompt ensembling, Tap-to-Zoom viewer, focus-only search history, BackHandler, scroll-to-top, draggable fast-scrollbar, and `Recently Added` default sort
- [x] Generate direct download link + scannable QR code in `docs/INSTALL.md` (`docs/install_qr.png`)
- [x] Finalize `docs/REPORT_NOTES.md` summarizing architecture trade-offs, `EXPERIMENTS.md` benchmark tables, physical device metrics, caption audit, score interpretation, and limitations
- [x] **Checkpoint 8 Final Review** — Ready to tag `v1.0.0` once Release Secrets are added on GitHub
