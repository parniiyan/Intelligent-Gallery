# ADR-004: Winning Multilingual Retrieval Model Selection

- **Status:** Proposed (Awaiting Approval)
- **Selection:** Pick **one** option.

## Context
Based on our locked 30-query Persian/English benchmark ([queries_fa_en.json](../eval/queries_fa_en.json)) and full ONNX INT8 export experiments ([EXPERIMENTS.md](../eval/EXPERIMENTS.md)), we must lock the single model architecture to ship on Android via first-launch verified download (ADR-002 / ADR-003). All candidates below use verified open-redistribution licenses (**Apache-2.0 / MIT**) and share a compatible text + image embedding space.

## Options Comparison (Measured ONNX INT8 / Deployable Configurations)

| Option | Checkpoints & Licenses | Est. APK Size* | Model Storage (Downloaded) | Offline Capability | Measured Accuracy & Latency (CPU) | Key Side Effects & Risks |
| :--- | :--- | :---: | :---: | :--- | :--- | :--- |
| **A2. Native Multilingual DistilBERT-CLIP (INT8)** | `sentence-transformers/clip-ViT-B-32-multilingual-v1` (Apache-2.0) + `openai/clip-vit-base-patch32` (MIT) | **~22–30 MB** | **213.8 MB** (`129.3 MB` text + `84.5 MB` vision + `1 MB` vocab) | **100% offline** after one-time download | **EN R@1=1.00, FA R@1=0.92, FA R@5=1.00**; Parity `0.976/0.997`; **12 ms** FA query; Bal. Acc `0.927` (`thr=0.266`) | Minor FA no-match FP (`1/6`); ~300–450 MB peak RAM on Android (well within 3 GB target). |
| **A1. Native Multilingual SigLIP 2 Base (INT8)** | `google/siglip2-base-patch16-224` (Apache-2.0) | **~22–30 MB** | **364.5 MB** (`270.0 MB` text + `94.5 MB` vision) | **100% offline** after one-time download | EN R@1=0.92, **FA R@1=0.75**, FA R@5=0.96; **Vision parity degraded (`0.760`)**; 98 ms FA query; Bal. Acc `0.906` | Severe INT8 quantization drop on vision tower (-21% FA R@1); 70% larger download; requires SentencePiece + higher RAM (~600–850 MB). |
| **B. FA→EN Translation (ML Kit) + English CLIP ViT-B/32 (INT8)** | `openai/clip-vit-base-patch32` (MIT) + Google ML Kit FA→EN (~30 MB) | **~25–33 MB** | **~180 MB** (`150 MB` CLIP + `30 MB` ML Kit FA pack) | **Offline after 2 separate downloads** | EN R@1=1.00; **MT proxy collapsed to FA R@1=0.29, 1406 ms**; Android ML Kit quality unverified until device test | Extra ML Kit dependency & offline failure mode; translation errors propagate directly into retrieval; slower end-to-end Persian queries. |

*\*APK bundles Compose UI, `onnxruntime-android`, 60 WebP images (`6.96 MB`), metadata, and FP16 gallery embeddings (`61 KB`).*

## Recommendation
**Option A2: Native Multilingual DistilBERT-CLIP (ONNX INT8, `512`-dim shared space, calibrated no-match threshold `0.2664`).**
Under real deployable INT8 quantization, it outperforms SigLIP 2 INT8 by **+17% on Persian R@1** (`0.92` vs. `0.75`) and **+8% on English R@1** (`1.00` vs. `0.92`) with near-lossless quantization parity (`0.976`/`0.997`), while being **41% smaller** (`213.8 MB`), **8.2× faster** (`12 ms`), 100% offline with zero translation dependency, and fully Apache-2.0 / MIT licensed.
