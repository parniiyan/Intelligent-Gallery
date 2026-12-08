# Implementation Tasks & Milestones

> **Progress Key:** `[ ]` Pending · `[/]` In Progress · `[x]` Done · `[-]` Deferred

---

## Phase 1: Planning & Architecture (Current)
- [x] Initialize Git repository with user credentials and remote
- [x] Create & approve ADR-001 (App Stack & Target Device — Option A)
- [x] Create & approve ADR-002 (Execution Architecture — Option A)
- [x] Create & approve ADR-003 (APK Size & Model Packaging — Option A)
- [x] Create `PLAN.md` and `TASKS.md` (awaiting approval before coding)

---

## Milestone 1: Dataset Sourcing, Licensing & Preprocessing Pipeline
- [ ] Write automated image-fetching script (`pipeline/fetch_dataset.py`) for 60 open-license images across 6 distinct categories (10 images/category)
- [ ] Auto-generate `SOURCES.md` with image ID, filename, category, source URL, author, and license
- [ ] Write preprocessing script (`pipeline/preprocess.py`) to resize/compress images to WebP (<=1280px), record dimensions & file size, and extract dominant color labels/hex
- [ ] Validate dataset integrity (60 readable images, 0 missing attributions, balanced categories)
- [ ] **Checkpoint 1 Review**

## Milestone 2: Automatic Image Captioning & Quality Log
- [ ] Write offline captioning script (`pipeline/generate_captions.py`) using a free open-source captioning model
- [ ] Populate auto-generated captions into `dataset/metadata.json` for all 60 images
- [ ] Generate `eval/caption_evaluation.md` comparing generated captions vs. actual image content (accuracy, omissions, hallucinations)
- [ ] **Checkpoint 2 Review**

## Milestone 3: Multilingual Benchmark, Model Selection (ADR-004) & ONNX Export
- [ ] Create `eval/queries_fa_en.json` with 25–30 paired Persian/English queries mapped to expected relevant image IDs *(pause for user review)*
- [ ] Implement `eval/benchmark.py` comparing Approach A (native multilingual encoder) vs. Approach B (FA→EN translation + lightweight CLIP)
- [ ] Log Recall@1/5/10, MRR, latency, model size, failure cases, and qualitative examples to `eval/results.md`
- [ ] Create `decisions/004-winning-model-selection.md` and get user approval for the shipped model
- [ ] Export winning model to quantized INT8 ONNX (+ tokenizer), compute FP16 gallery embeddings (`embeddings.fp16.bin`), verify cosine parity vs. PyTorch, and generate SHA-256 manifest
- [ ] **Checkpoint 3 Review**

## Milestone 4: Android Project Scaffold, Gallery Grid & Image Details View
- [ ] Scaffold Native Kotlin + Jetpack Compose project (`android/`, `minSdk 26`, `targetSdk 35`, `arm64-v8a`, Material 3, RTL support)
- [ ] Add GitHub Actions CI workflow (`.github/workflows/android.yml`) to run unit tests and build APK
- [ ] Bundle WebP gallery images and `gallery_metadata.json` into Android `assets/`
- [ ] Implement Gallery Grid screen (Coil thumbnails, category badges, responsive columns)
- [ ] Implement Image Details screen (full-size image, filename, category, dimensions, dominant color, auto-caption, source URL, license)
- [ ] **Checkpoint 4 Review**

## Milestone 5: Core Search Engine, Filters, Sorting & Search History (TDD)
- [ ] Write unit tests first for cosine similarity ranking, Top-K slicing, min-threshold filtering, and low/no-match detection
- [ ] Write unit tests first for category + dominant color filtering and sorting (similarity, resolution, file size)
- [ ] Implement pure Kotlin `SearchEngine` and `GalleryFilter` passing all tests
- [ ] Implement Room-backed `SearchHistoryRepository` (save, list recent, tap to re-run, clear) with unit/integration tests
- [ ] Wire Filter/Sort bottom sheet, Top-K selector, similarity score badges, and Search History UI chips
- [ ] **Checkpoint 5 Review**

## Milestone 6: First-Launch Model Downloader & On-Device Multilingual Text Search
- [ ] Upload quantized ONNX model artifacts + SHA-256 manifest to GitHub Releases (or HF repo)
- [ ] Implement `ModelDownloadManager` with progress bar, retry/resume, and SHA-256 verification (plus tests)
- [ ] Integrate ONNX Runtime Mobile text encoder (+ tokenizer, and ML Kit FA→EN translator if Approach B won)
- [ ] Connect Search Bar to live on-device English & Persian text-to-image search (consecutive queries, RTL input, graceful low/no-match UI)
- [ ] **Checkpoint 6 Review**

## Milestone 7: Image-to-Image Search
- [ ] Write unit tests verifying Kotlin image preprocessing (resize, center-crop, RGB normalization) matches Python reference tensors
- [ ] Integrate ONNX Runtime Mobile vision encoder for live image embedding extraction
- [ ] Add Android Photo Picker button in Search Bar and "Find Similar" action on Image Details screen
- [ ] Connect image embeddings to `SearchEngine` with full filter/sort/Top-K support
- [ ] **Checkpoint 7 Review**

## Milestone 8: Release APK Optimization, Distribution & Academic Deliverables
- [ ] Configure R8 code/resource shrinking and release signing; verify `arm64-v8a` APK size (~20–30 MB)
- [ ] Run end-to-end verification across all 10 functional requirements (offline search, FA/EN, image-to-image, filters, history, details)
- [ ] Publish final Release APK to GitHub Releases and generate direct download link + QR code in `docs/INSTALL.md`
- [ ] Finalize `docs/REPORT_NOTES.md` summarizing architecture trade-offs, benchmark tables, caption audit, and limitations for the 3–5 page academic report & presentation
- [ ] **Checkpoint 8 Final Review**
