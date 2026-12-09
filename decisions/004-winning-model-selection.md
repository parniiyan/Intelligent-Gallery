# ADR-004: Winning Multilingual Retrieval Model Selection

- **Status:** Approved — **Option A2 (Native Multilingual DistilBERT-CLIP INT8)**
- **Selection:** Pick **one** option.

## Context
Based on our locked 30-query Persian/English benchmark ([queries_fa_en.json](../eval/queries_fa_en.json)) and full ONNX INT8 export experiments ([EXPERIMENTS.md](../eval/EXPERIMENTS.md)), we lock the single model architecture to ship on Android via first-launch verified download (ADR-002 / ADR-003). All candidates below use verified open-redistribution licenses (**Apache-2.0 / MIT**) and share a compatible text + image embedding space.

## Options Comparison (Measured Desktop ONNX INT8 / Deployable Configurations)

| Option | Checkpoints & Licenses | Est. APK Size* | Complete Model Bundle (Downloaded) | Offline Capability | Desktop Accuracy & Latency (Not Android-Validated Yet) | Key Side Effects & Risks |
| :--- | :--- | :---: | :---: | :--- | :--- | :--- |
| **A2. Native Multilingual DistilBERT-CLIP (INT8)** | `sentence-transformers/clip-ViT-B-32-multilingual-v1` (`58edf8ca`, Apache-2.0) + `openai/clip-vit-base-patch32` (`3d74acf9`, MIT) | **~22–30 MB** | **214.75 MB** (`84.53 MB` vision + `129.27 MB` text + `0.95 MB` `vocab.txt`) | **100% offline** after one-time verified download | **EN R@1=1.00, FA R@1=0.92, FA R@5=1.00**; Parity `0.976/0.997`; **12 ms** desktop FA query; Bal. Acc `0.927` (provisional `thr=0.2664`) | Desktop latency is not Android performance; requires physical Android validation (M6/M7) and held-out threshold check; ~300–450 MB est. peak RAM. |
| **A1. Native Multilingual SigLIP 2 Base (INT8)** | `google/siglip2-base-patch16-224` (`75de2d55`, Apache-2.0) | **~22–30 MB** | **364.5 MB** (`94.5 MB` vision + `270.0 MB` text) | **100% offline** after one-time download | EN R@1=0.92, **FA R@1=0.75**, FA R@5=0.96; **Vision parity degraded (`0.760`)**; 98 ms desktop FA query | Severe INT8 quantization drop on vision tower (-21% FA R@1); 70% larger download; higher mobile RAM pressure. |
| **B. FA→EN Translation (ML Kit) + English CLIP ViT-B/32 (INT8)** | `openai/clip-vit-base-patch32` (MIT) + Google ML Kit FA→EN (~30 MB) | **~25–33 MB** | **~180 MB** (`150 MB` CLIP + `30 MB` ML Kit FA pack) | **Offline after 2 separate downloads** | EN R@1=1.00; **MT proxy collapsed to FA R@1=0.29, 1406 ms** | Extra ML Kit dependency & offline failure mode; translation errors propagate directly into retrieval. |

*\*APK bundles Compose UI, `onnxruntime-android`, 60 WebP images (`6.96 MB`), metadata, and FP16 gallery embeddings (`61.4 KB`).*

## Locked Decision & Conditions
**Approved:** **Option A2 — Native Multilingual DistilBERT-CLIP (ONNX INT8, `512`-dim shared space, complete bundle `214.75 MB`).**

Approval is bound by five mandatory engineering conditions tracked in [TASKS.md](../TASKS.md):
1. **Verified Cross-Modal Compatibility:** Documented checkpoint provenance confirming `sentence-transformers/clip-ViT-B-32-multilingual-v1` is explicitly trained via multilingual knowledge distillation onto `openai/clip-vit-base-patch32`'s image space, corroborated by empirical positive-vs-negative cosine separation in [EXPERIMENTS.md](../eval/EXPERIMENTS.md).
2. **Provisional Text No-Match Threshold:** `0.2664` is a provisional benchmark-derived default, evaluated without re-tuning on a separate held-out FA/EN validation set (`eval/heldout_fa_en.json`) with small-sample limitations documented.
3. **Independent Image-to-Image Threshold:** Image-to-image retrieval and its rejection threshold are evaluated independently in M7 (never reusing `0.2664` without evidence).
4. **Physical Android Device Validation:** Desktop latency (`12 ms`) is not treated as Android performance. Cold/warm text & image latency, end-to-end search latency, model load time, peak RAM, actual storage, and `onnxruntime-android` execution must be verified on physical Android hardware in M6/M7.
5. **Reliable Model Download (`214.75 MB`):** Temp-file download, SHA-256 verification against versioned `manifest.json`, atomic activation, free-space check, interrupted-download recovery, and preserving prior valid models until replacement succeeds.
