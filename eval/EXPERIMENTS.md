# Multilingual Retrieval Experiments Log

## 1. Environment & Dataset Configuration
| Item | Information |
| :--- | :--- |
| **Run Date** | `2026-12-09` |
| **Dataset** | `dataset/metadata.json` v1.0.0 — **60 images** (6 categories × 10 images, WebP <=1024px) |
| **Benchmark** | `eval/queries_fa_en.json` v1.0.0 (`approved_locked`) — **24 paired FA/EN retrieval queries** + **6 paired FA/EN no-match queries** |
| **Hardware** | Local Windows 11 laptop CPU (no GPU used for inference) |
| **Software** | Python `3.13.7`, PyTorch `2.11.0+cpu`, ONNX `1.23.2`, ONNX Runtime `1.32.0` |
| **Scripts** | `eval/benchmark.py` (FP32), `eval/export_and_quantize_candidates.py` (ONNX opset 17 + dynamic QUInt8) |

---

## 2. Candidate Checkpoints, Licenses & Preprocessing Specs

| ID | Approach | Exact Checkpoint(s) & Commit SHA | License (Redistribution) | Exact Preprocessing |
| :--- | :--- | :--- | :--- | :--- |
| **A1** | Native Multilingual (SigLIP 2 Base) | `google/siglip2-base-patch16-224` (`75de2d55ec2d0b4efc50b3e9ad70dba96a7b2fa2`) | **Apache-2.0** (Permitted: academic + GitHub Releases) | Image: RGB resize `224×224`, `mean=[0.5,0.5,0.5]`, `std=[0.5,0.5,0.5]`. Text: Gemma SentencePiece (256k), lowercase, `padding="max_length"`, `max_length=64`. Dim: `768`. |
| **A2** | Native Multilingual (DistilBERT-CLIP) | Text: `sentence-transformers/clip-ViT-B-32-multilingual-v1` (`58edf8cada9e398793dca955574a48cbb7f18be2`)<br>Vision: `openai/clip-vit-base-patch32` (`3d74acf9a28c67741b2f4f2ea7635f0aaf6f0268`) | **Apache-2.0** (text) + **MIT** (vision) (Permitted: academic + GitHub Releases) | Image: RGB bicubic resize shortest edge `224` + `224×224` center crop, `mean=[0.48145466, 0.4578275, 0.40821073]`, `std=[0.26862954, 0.26130258, 0.27577711]`. Text: Multilingual DistilBERT WordPiece (119k `vocab.txt`), `max_length=128`, attention-masked mean pool + linear projection `768→512`. Dim: `512`. |
| **B** | FA→EN Translation + English CLIP | MT proxy: `Helsinki-NLP/opus-mt-mul-en` (`848eae0c1676cfce9bb791c200e8228e5a6396ff`)<br>CLIP: `openai/clip-vit-base-patch32` (`3d74acf9a28c67741b2f4f2ea7635f0aaf6f0268`) | **CC-BY-4.0 / Apache-2.0** (MT proxy; ML Kit on Android ~30 MB) + **MIT** (CLIP) | Same CLIP `224×224` vision preprocessing. Text: FA→EN MT step followed by CLIP BPE (49k vocab, `max_length=77`). Dim: `512`. |

---

## 3. Retrieval Results (24 Paired FA/EN Queries)

| Run | Precision | EN R@1 | EN R@5 | EN MRR | FA R@1 | FA R@5 | FA MRR | FA–EN Gap (R@1 / MRR) | FA End-to-End Latency |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **A1 (SigLIP 2)** | FP32 | `1.000` | `1.000` | `1.000` | `0.958` | `1.000` | `0.979` | `-0.042 / -0.021` | `136 ms` |
| **A1 (SigLIP 2)** | **ONNX INT8** | `0.917` | `1.000` | `0.944` | **`0.750`** | `0.958` | `0.840` | `-0.167 / -0.105` | `98 ms` |
| **A2 (M-CLIP)** | FP32 | `0.958` | `1.000` | `0.979` | `0.875` | `1.000` | `0.938` | `-0.083 / -0.042` | `20 ms` |
| **A2 (M-CLIP)** | **ONNX INT8** | **`1.000`** | **`1.000`** | **`1.000`** | **`0.917`** | **`1.000`** | **`0.958`** | **`-0.083 / -0.042`** | **`12 ms`** |
| **B (Translate+CLIP)** | FP32 | `1.000` | `1.000` | `1.000` | `0.292` | `0.458` | `0.394` | `-0.708 / -0.606` | `1406 ms` *(1345 ms MT + 61 ms CLIP)* |

---

## 4. No-Match Evaluation & Threshold Calibration (6 Paired FA/EN No-Match Queries)

| Run | Calibrated Threshold | Balanced Accuracy | EN No-Match Det. / FP | FA No-Match Det. / FP | Max No-Match Score (EN / FA) |
| :--- | :---: | :---: | :---: | :---: | :---: |
| **A1 (SigLIP 2 FP32)** | `0.0321` | `1.000` | `1.000 / 0.000` | `1.000 / 0.000` | `0.0033 / 0.0206` |
| **A1 (SigLIP 2 INT8)** | `0.0858` | `0.906` | `1.000 / 0.000` | `0.833 / 0.167` | `0.0534 / 0.0905` |
| **A2 (M-CLIP FP32)** | `0.2597` | `0.917` | `1.000 / 0.000` | `0.833 / 0.167` | `0.2498 / 0.2695` |
| **A2 (M-CLIP INT8)** | **`0.2664`** | **`0.927`** | **`1.000 / 0.000`** | **`0.833 / 0.167`** | `0.2568 / 0.2753` |
| **B (Translate+CLIP FP32)** | `0.2747` | `0.760` | `1.000 / 0.000` | `1.000 / 0.000` | `0.2345 / 0.2722` |

---

## 5. ONNX Export, Quantization Degradation & Operator Compatibility

| Model | Vision INT8 | Text INT8 | Total INT8 Size | FP32 vs. INT8 Cosine Parity (Image / Text) | ONNX Opset & Operator Verification |
| :--- | :---: | :---: | :---: | :---: | :--- |
| **A1 (SigLIP 2)** | `94.5 MB` | `270.0 MB` | **`364.5 MB`** | **`0.7603`** *(severe drift)* / `0.9737` | Standard `ai.onnx` opset 17 (25 vision ops, 18 text ops); supported by `onnxruntime-android`. |
| **A2 (M-CLIP)** | `84.5 MB` | `129.3 MB` | **`213.8 MB`** | **`0.9762`** / **`0.9972`** *(near-lossless)* | Standard `ai.onnx` opset 17 (23 vision ops, 30 text ops); supported by `onnxruntime-android`. |

---

## 6. Qualitative Failure Analysis & Key Findings
1. **Why Approach B (Translate + CLIP) Failed on Persian (`FA R@1 = 0.29`):**
   - `Helsinki-NLP/opus-mt-mul-en` suffers severe domain/corpus bias (Bible/religious corpora) on Persian phrases:
     - `آبشار روی صخره‌ها` (*waterfall flowing over rocks*) → *"And the waters prevailed upon the rock face."*
     - `تپه‌های شنی کویر هنگام غروب آفتاب` (*desert sand dunes at sunset*) → *"The feet of the deafman when he goeth up to the sun:"*
     - `عکس نزدیک از یک گربه خانگی` (*close-up portrait of a domestic cat*) → *"Now the fig tree is near to one end of the spring..."*
   - Even with a cleaner mobile translator (Google ML Kit, ~30 MB pack), translation introduces a second model download, extra latency, offline-unavailability failure modes, and error propagation that native multilingual encoders avoid.
2. **Why Dynamic INT8 Broke SigLIP 2 Vision (`0.7603` cosine parity):**
   - SigLIP 2 Base dominates in FP32 (`FA R@1 = 0.96`), but dynamic QUInt8 quantization causes severe activation/weight drift in its ViT vision tower, dropping Persian `R@1` by **-20.8 percentage points** (`0.958 → 0.750`) while still weighing `364.5 MB`.
3. **Why A2 (Multilingual DistilBERT-CLIP INT8) Wins for Mobile Deployment:**
   - Retains near-lossless cosine parity (`0.9762` image / `0.9972` text), achieves **EN R@1 = 1.00, FA R@1 = 0.92, FA R@5 = 1.00**, runs **8.2× faster** (`12 ms` vs. `98 ms`), is **41% smaller** (`213.8 MB` vs. `364.5 MB`), uses a simple WordPiece `vocab.txt` tokenizer, and is 100% Apache-2.0 / MIT licensed.
   - *Remaining minor failure cases in A2:* `R03` (*waterfall*) ranks `img_006` (river gorge) #1 and `img_005` (waterfall) #2 in Persian; `R04` (*desert dunes at sunset*) ranks `img_046` (orange Icelandic mountain trail) #1 and `img_007` (dunes) #2 in Persian. Both are recovered at Top-2 (`Recall@5 = 1.00`).

---

## 7. Cross-Modal Alignment Provenance & Untuned Held-Out Validation (ADR-004 Conditions 1 & 2)

### A. Cross-Modal Alignment Evidence (`clip-ViT-B-32-multilingual-v1` ↔ `openai/clip-vit-base-patch32`)
- **Upstream Provenance:** `sentence-transformers/clip-ViT-B-32-multilingual-v1` (commit `58edf8cada9e398793dca955574a48cbb7f18be2`, Apache-2.0) explicitly documents multilingual knowledge distillation onto `CLIP-ViT-B-32` (`openai/clip-vit-base-patch32`, commit `3d74acf9a28c67741b2f4f2ea7635f0aaf6f0268`, MIT).
- **Empirical Alignment on Our 60-Image Gallery (`embeddings.fp16.bin` vs. BLIP Captions):**
  - Matched `(caption_i, image_i)` mean cosine: **`0.3054`** (min `0.2259`).
  - Mismatched `(caption_i, image_j, i≠j)` mean cosine: **`0.1576`** (95th percentile `0.2218`).
  - Mean alignment margin: **`+0.1478`**; exact 1-of-60 caption→image `Recall@1 = 0.750` (confirming true shared cross-modal geometry, not merely matching dimensions).

### B. Held-Out Validation of Untuned Provisional Threshold (`0.2664`)
Evaluated **without re-tuning** on `eval/heldout_fa_en.json` (**16 disjoint queries**: 4 EN + 4 FA retrieval, 4 EN + 4 FA no-match):

| Split | Metric | Result (Untuned `thr = 0.2664`) |
| :--- | :--- | :---: |
| **EN Retrieval (4 queries)** | Recall@1 / Recall@5 / MRR | `0.750` / `1.000` / `0.833` |
| **FA Retrieval (4 queries)** | Recall@1 / Recall@5 / MRR | `1.000` / `1.000` / `1.000` |
| **Retrieval Pass Rate (`≥ 0.2664`)** | EN / FA | `75.0%` (3/4; `H_R01` = `0.2565`) / `100.0%` (4/4) |
| **No-Match Rejection (`< 0.2664`)** | EN / FA | **`100.0%` (4/4, FP=0%)** / **`100.0%` (4/4, FP=0%)** |
| **Max No-Match Top-1 Score** | EN / FA | `0.2517` / `0.2389` |

- **Small-Sample Limitation:** The held-out set contains only 16 queries (4 pairs per group), so `0.2664` remains a **provisional default** (adjustable by the user via the min-similarity filter slider) and is **not** reused for image-to-image search (evaluated independently in M7).
- **Final Release Bundle (`v1.0.0`):** `vision_int8.onnx` (`84.53 MB`) + `text_int8.onnx` (`129.27 MB`) + `vocab.txt` (`0.95 MB`) = **`214.75 MB`** (`pipeline/model_manifest.json`); FP16 gallery index (`dataset/embeddings.fp16.bin`) = **`61.4 KB`**; Kotlin parity fixtures saved in `eval/reference_parity/parity_vectors.json`.

---

## 8. Physical Android Device Benchmarks (M6 Text Search) & Short-Query / Image-to-Image Calibration

### A. Physical Android Device Measurements (`v0.6.0` Debug APK, `onnxruntime-android:1.20.0`, `arm64-v8a`)
| Metric | Measured Value |
| :--- | :---: |
| **Debug APK Download Size (unminified + ORT)** | `43.81 MB` *(M4 baseline without ORT: `25.08 MB`)* |
| **Downloaded Model Bundle (`v1.0.0`, SHA-256 verified)** | `214.75 MB` |
| **Text Model Cold Load Time (`text_int8.onnx` + `vocab.txt`)** | `2010 ms` |
| **Cold Text Query Inference** | `29 ms` |
| **Warm Text Query Inference** | `24 ms` |
| **End-to-End Text Search (tokenize + ONNX + cosine + rank)** | `61 ms` |
| **Observed Heap Usage (JVM + Native)** | `397.8 MB` *(well within 3 GB RAM target)* |

### B. Short-Query CLIP Prompt Templating (1–2 Word EN/FA Queries)
Bare 1-word queries (`"dog"`, `"سگ"`, `"فرش"`) score ~`0.02–0.03` lower than full captions due to CLIP's caption-trained distribution (and the **CLIP Modality Gap**, where strong text–image matches lie in `0.24–0.38` rather than `0.80–1.00`). Wrapping 1–2 word queries in `"a photo of a <q>"` (EN) / `"عکس یک <q>"` (FA) with provisional short-query threshold `0.248` fixed single-word misses (`dog`: wrong `0.242` → right `img_013` `0.274`; `فرش`: wrong `0.233` → right `img_058` `0.254`; `سگ`: `0.248` → `0.264`) while keeping no-match queries (`astronaut` `0.230`, `فضانورد` `0.232`) rejected.

### C. Independent Image-to-Image Similarity Calibration (ADR-004 Condition 3)
Measured across all `60 × 59 = 3,540` off-diagonal pairs in `embeddings.fp16.bin` (`vision_int8.onnx`):
- **Same-category pairs:** `mean = 0.579`, `p25 = 0.492`
- **Different-category pairs:** `mean = 0.471`, `p90 = 0.566`, `p95 = 0.601`
- **Provisional Image-to-Image Default Threshold:** **`0.58`** (strictly separate from text-to-image `0.2664` / `0.248`, adjustable in Filters).


