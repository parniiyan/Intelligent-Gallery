# ADR-001: App Stack & Target Device

- **Status:** Approved — **Option A (Native Kotlin + Jetpack Compose)**
- **Selection:** Pick **one** option.

## Context
We need an installable Android APK (direct link / QR code) supporting 50+ gallery browsing, semantic text/image search, Persian (RTL) + English UI, and local or hybrid ML inference on a \$0 budget.

*Local environment note:* JDK 21, Node.js, Python 3.13, and Git are installed. Android SDK and Flutter are not yet installed (APK builds can run via Gradle + Android cmdline-tools locally and/or free GitHub Actions CI).

## Options Comparison

| Option | Target Baseline | Est. Base APK (no ML/images) | Total Storage (app only) | Offline Capability | Latency / RAM Impact | Key Side Effects & Risks |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **A. Native Kotlin + Jetpack Compose** | `minSdk 26` (Android 8.0), `arm64-v8a`, 3 GB RAM | **~6–10 MB** | ~25–35 MB | Full | Lowest overhead; direct JNI to ONNX Runtime / ML Kit; ~60–90 MB base RAM | Android-only (no iOS); requires Android SDK / Gradle setup. |
| **B. Flutter (Dart)** | `minSdk 24` (Android 7.0), `arm64-v8a`, 3 GB RAM | **~16–22 MB** | ~50–65 MB | Full | Extra Dart/Skia engine (~100–140 MB base RAM); ONNX/ML Kit require platform channels or third-party FFI plugins | Larger base APK; Flutter SDK (~2 GB) must be installed; native ML plugin friction. |
| **C. React Native (Bare / Expo)** | `minSdk 24` (Android 7.0), `arm64-v8a`, 3 GB RAM | **~22–30 MB** | ~65–85 MB | Full | JS/Hermes bridge overhead (~120–170 MB base RAM); custom native modules needed for ONNX Runtime & ML Kit | Highest APK & RAM footprint; Expo Go cannot run custom native ML libs (requires custom dev build). |

## Recommendation
**Option A: Native Kotlin + Jetpack Compose (`minSdk 26`, `targetSdk 35`, `arm64-v8a`, 3 GB RAM floor).**
It gives the smallest APK and lowest RAM footprint, has first-party support for ONNX Runtime Mobile, ML Kit, Room, and Coil without cross-platform bridge bugs, and handles Persian RTL layouts natively.
