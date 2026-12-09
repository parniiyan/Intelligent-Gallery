# Installation Guide — Intelligent Multilingual Image Search Gallery

## 1. Direct APK Download & QR Code
- **Direct Download Link (Latest Signed Release):**  
  https://github.com/parniiyan/Intelligent-Gallery/releases/latest/download/IntelligentGallery-v1.0.0-arm64.apk
- **Releases Page:**  
  https://github.com/parniiyan/Intelligent-Gallery/releases
- **Target Device:** Android **8.0+ (API 26+)**, `arm64-v8a` CPU, **3 GB RAM** recommended.

![Scan to download Intelligent Gallery APK](install_qr.png)

---

## 2. Quick Install Steps (2–3 Minutes)
1. Scan the QR code above (or open the direct APK link on your Android phone) and download `IntelligentGallery-v1.0.0-arm64.apk`.
2. Tap the downloaded APK → if prompted, allow **Install unknown apps** for your browser/file manager → tap **Install**.
3. Open **Intelligent Gallery**:
   - **Immediate Offline Mode (0 MB extra download):** Browse all 60 curated photos, filter by category/dominant color, sort by size/resolution/filename, run keyword search, view full image details & licenses, and use **Find Similar Images**.
   - **Optional Multilingual AI Mode (one-time `214.75 MB` SHA-256 verified download):** Tap **Download Offline Models** in the setup banner (or the cloud icon in the top bar) to unlock 100% offline **Persian & English semantic search**, **Photo Picker Image-to-Image search**, and **`+` Add Device Photo** with automatic on-device multi-category & caption tagging.

---

## 3. Five-Part Size & Storage Footprint

| Measurement | Size | Notes |
| :--- | :---: | :--- |
| **APK Download Size** | `43.81 MB` *(Debug unminified)* / *(Release R8 shrunk measured on `v1.0.0` tag)* | Includes Compose UI, `onnxruntime-android:1.20.0` (`arm64-v8a`), 60 WebP images (`6.96 MB`), metadata, and FP16 index (`61.4 KB`). Deviation from initial 20–30 MB target is due to full `onnxruntime-android` native `.so` (~18 MB) required to support all opset-17 quantized operators cleanly. |
| **Dataset Storage (Bundled)** | `7.02 MB` | 60 WebP images (`<=1024px, q=80`: `6.96 MB`) + `gallery_metadata.json` + `embeddings.fp16.bin` (`61.4 KB`). |
| **Model Storage (Optional Download)** | `214.75 MB` | `text_int8.onnx` (`129.27 MB`) + `vision_int8.onnx` (`84.53 MB`) + `vocab.txt` (`0.95 MB`), verified via SHA-256 against `model_manifest.json`. |
| **Additional Storage** | `< 2 MB` | Search history JSON + Coil thumbnail cache + any user-added WebP photos (~120 KB each). |
| **Translation Model Storage** | `0 MB` | Native multilingual encoder requires **no** separate translation pack. |

---

## 4. Release Signing Setup (GitHub Actions Secrets)
Release signing credentials are **never committed to Git**. To build and publish signed `v1.0.0` releases automatically:
1. Generate a one-time local release keystore (outside the repo):
   ```powershell
   keytool -genkeypair -v -keystore release.keystore -alias gallery-release -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Base64-encode `release.keystore`:
   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("release.keystore")) | Set-Clipboard
   ```
3. In GitHub → **Settings → Secrets and variables → Actions**, add 4 secrets:
   - `RELEASE_KEYSTORE_BASE64`
   - `RELEASE_KEYSTORE_PASSWORD`
   - `RELEASE_KEY_ALIAS` (`gallery-release`)
   - `RELEASE_KEY_PASSWORD`
4. Tag and push `v1.0.0`:
   ```powershell
   git tag v1.0.0
   git push origin v1.0.0
   ```
   GitHub Actions runs all JVM tests, builds the R8-shrunk signed release APK, verifies its signature with `apksigner verify`, and publishes `IntelligentGallery-v1.0.0-arm64.apk` to GitHub Releases.
