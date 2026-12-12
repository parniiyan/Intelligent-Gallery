# Installation Guide — Lumina Gallery

**Author:** Parniyan Arif · **Platform:** Android 8.0+ (API 26+, `arm64-v8a`, 3 GB RAM recommended)

## 1. Direct APK Download & QR Code
- **Direct Download Link (Latest Signed Release):**  
  https://github.com/parniiyan/Intelligent-Gallery/releases/latest/download/IntelligentGallery-v1.0.0-arm64.apk
- **Releases Page:**  
  https://github.com/parniiyan/Intelligent-Gallery/releases

![Scan to download Lumina Gallery APK](install_qr.png)

---

## 2. Quick Install Steps (2–3 Minutes)
1. Scan the QR code above (or open the direct APK link on your Android phone) and download `IntelligentGallery-v1.0.0-arm64.apk`.
2. Tap the downloaded APK → if prompted, allow **Install unknown apps** → tap **Install**.
3. Open **Lumina Gallery**:
   - **Immediate Offline Mode (0 MB extra download):** Browse all **100 curated open-license photos**, tap any photo for details & **Tap-to-Zoom** full-screen viewer, filter by **32 dynamic categories** & **17 colored dominant color swatches** (multi-select), sort (`Recently Added`, `Largest File`, `Highest Resolution`, `Filename`), run offline keyword search, and use **Find Similar Images**.
   - **Optional Multilingual AI Mode (one-time `214.75 MB` SHA-256 verified download):** Tap **Download Models** in the setup banner (or `⋮ → Download Offline AI`) to unlock 100% offline **Persian & English Dual-Index semantic search**, **Photo Picker Image-to-Image search**, and **`+` Add Device Photo** with automatic on-device multi-category & caption tagging.

---

## 3. Five-Part Size & Storage Footprint

| Measurement | Size | Notes |
| :--- | :---: | :--- |
| **APK Download Size** | `~49 MB` *(Debug unminified, 100 photos)* / *(Release R8 shrunk measured on `v1.0.0` tag)* | Includes Compose UI, `onnxruntime-android:1.20.0` (`arm64-v8a`), 100 WebP images (`12.42 MB`), metadata, and FP16 visual/caption/concept indexes (`365 KB`). Deviation from initial 20–30 MB target is due to full `onnxruntime-android` (~18 MB) + expanding the dataset from 50 to 100 photos. |
| **Dataset Storage (Bundled)** | `12.78 MB` | 100 WebP images (`<=1024px, q=80`: `12.42 MB`) + `gallery_metadata.json` + `embeddings.fp16.bin` (`100 KB`) + `caption_embeddings.fp16.bin` (`100 KB`) + `concepts.fp16.bin` (`165 KB`). |
| **Model Storage (Optional Download)** | `214.75 MB` | `text_int8.onnx` (`129.27 MB`) + `vision_int8.onnx` (`84.53 MB`) + `vocab.txt` (`0.95 MB`), verified via SHA-256 against `model_manifest.json`. |
| **Additional Storage** | `< 2 MB` | Search history JSON + Coil thumbnail cache + any user-added WebP photos (~120 KB each). |
| **Translation Model Storage** | `0 MB` | Native multilingual encoder requires **no** separate translation pack. |

---

## 4. Release Signing & Publishing (`v1.0.0` — Zero Future Update Conflicts)
Release signing credentials are **never committed to Git**. Using a single persistent release keystore in GitHub Actions Secrets ensures every future release APK installs seamlessly as an update with zero package conflicts:
1. Generate your release keystore (outside the repo):
   ```powershell
   & "C:\Users\Lenovo\.vscode\jdk 21\bin\keytool.exe" -genkeypair -v -keystore "$env:USERPROFILE\gallery-release.keystore" -alias gallery-release -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Copy Base64-encoded keystore to clipboard:
   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\gallery-release.keystore")) | Set-Clipboard
   ```
3. In GitHub → **Settings → Secrets and variables → Actions**, add:
   - `RELEASE_KEYSTORE_BASE64` (paste from clipboard)
   - `RELEASE_KEYSTORE_PASSWORD`
   - `RELEASE_KEY_ALIAS` (`gallery-release`)
   - `RELEASE_KEY_PASSWORD`
4. Push `main` and publish tag `v1.0.0`:
   ```powershell
   git push origin main
   git tag v1.0.0
   git push origin v1.0.0
   ```
   GitHub Actions runs all JVM tests, builds the R8-shrunk signed release APK, verifies its signature with `apksigner verify`, and publishes `IntelligentGallery-v1.0.0-arm64.apk` to GitHub Releases so `docs/install_qr.png` works immediately.
