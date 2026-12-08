# ADR-003: APK Size & Model Packaging

- **Status:** Approved — **Option A (Thin APK + First-Launch Model Download)**
- **Selection:** Pick **one** option.

## Context
The APK must install quickly via direct download link or QR code without silently bundling huge raw models. All options below include standard build optimizations: **R8 code/resource shrinking**, **`arm64-v8a`-only ABI**, **WebP-compressed gallery images** (~120–180 KB each), and **FP16 pre-computed embeddings** (~100–200 KB).

## Options Comparison

| Option | Est. APK Size | Total On-Device Storage | Offline Capability | Latency / RAM Impact | Key Side Effects & Risks |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **A. Thin APK + First-Launch Model Download** *(APK holds app, WebP gallery, pre-computed index, & ONNX Runtime; quantized INT8 model + optional ML Kit pack fetched once from GitHub Releases / HF CDN with progress bar & SHA-256 check)* | **~20–30 MB** | **~120–210 MB** *(MobileCLIP+ML Kit)* or **~300–600 MB** *(SigLIP 2)* | **Offline after one-time ~15–30s setup** | Same runtime latency/RAM as bundled; ~15–30s one-time download on Wi-Fi | Requires internet once on first launch; must handle download resume/retry cleanly. |
| **B. Self-Contained APK (Bundled INT8 Models)** *(Quantized models packed directly into `assets/`)* | **~100–135 MB** *(MobileCLIP)* or **~220–580 MB** *(SigLIP 2)* | **~140–650 MB** | **100% offline from second 0** | Zero first-launch wait; same runtime RAM | Heavy APK download over mobile data/QR; violates lightweight APK goal; GitHub Release/messaging share limits if >100 MB. |
| **C. Thin APK + Remote API Only** *(No ONNX Runtime or ML models on device; pairs only with ADR-002 Option B)* | **~12–18 MB** | **~25–40 MB** | **Online required** for every search | Lowest RAM (<120 MB); network-dependent latency | Cannot search offline; inherits all free-API uptime, cold-start, and rate-limit risks. |

## Recommendation
**Option A: Thin APK + First-Launch Model Download (with R8 shrinking, `arm64-v8a` only, and WebP gallery images).**
It keeps the installable APK lightweight (~20–30 MB) for instant QR/link installs while still delivering fully offline semantic search after a single verified model download.
