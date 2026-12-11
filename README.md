<div align="center">
  <img src="docs/assets/vgnotes-icon-192.png" alt="VGnotes logo" width="96" height="96" />
  <h1>VGnotes</h1>
  <p><em>Very Good Notes</em> — <strong>Local-first, open-source handwriting, PDF annotation, synced audio &amp; AI note-taking for Android tablets.</strong></p>

  <p>
    <a href="https://github.com/pacale/vgnotes/releases"><img src="https://img.shields.io/github/v/release/pacale/vgnotes?include_prereleases&style=flat-square&color=1F5EFF" alt="Latest Release" /></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPLv3-222222?style=flat-square" alt="License: GPLv3" /></a>
    <img src="https://img.shields.io/badge/Android-13%2B%20Tablets%20(arm64)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 13+ Tablets" />
    <img src="https://img.shields.io/badge/Privacy-100%25%20Local%20%C2%B7%20Zero%20Telemetry-0F766E?style=flat-square" alt="Zero Telemetry" />
  </p>

  <p>
    <a href="https://pacale.github.io/vgnotes/">Website</a> ·
    <a href="https://github.com/pacale/vgnotes/releases">Download APK</a> ·
    <a href="PRIVACY.md">Privacy Policy</a> ·
    <a href="#italiano">Italiano</a>
  </p>
</div>

---

## Screenshots

*Captured on a Redmi Pad 2 Pro (Android 15, signed `v1.0.0-beta.2` release build).*

<table>
  <tr>
    <td><img src="docs/screenshots/03-editor-light.png" alt="VGnotes tablet editor with floating Pen Box and beige grid paper (Light)" /></td>
    <td><img src="docs/screenshots/03-editor-dark.png" alt="VGnotes tablet editor with floating Pen Box (Dark)" /></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/02-home-light.png" alt="VGnotes tablet library with live note thumbnails" /></td>
    <td><img src="docs/screenshots/04-split-screen.png" alt="VGnotes side-by-side Split Screen with auto-rotated Pen Box" /></td>
  </tr>
</table>

## Why VGnotes

Android tablets deserve a fast, distraction-free notebook built specifically for stylus writing — without mandatory accounts, subscriptions, or cloud lock-in.

- **Low-Latency Native Ink:** Built on Jetpack Ink with hardware pressure, tilt, handwriting stabilizer, palm rejection (Android 13+ `FLAG_CANCELED`), hold-to-shape snapping, and multi-OEM stylus side-button remapping.
- **Floating Pen Box & Arc Menu:** Keep your custom pen presets in a compact floating dock that rotates automatically along screen edges, plus a customizable radial Arc Menu.
- **Paged & Infinite Canvases + Vector PDF:** Annotate multi-page PDFs and PowerPoint decks (offline `.pptx` conversion), create Study Tape recall masks, insert offline LaTeX formulas, connectors, stickers (`.excalidrawlib`), and clickable visual page bookmarks.
- **Stroke-Synced Audio & 100% Offline Transcription:** Record lectures with a floating audio dock matched to the Pen Box; tap any handwritten stroke to jump to that moment in the audio, and transcribe offline on-device via `sherpa-onnx` (FastConformer / Whisper / Parakeet).
- **Split Screen & Optional AI Studio (BYOK):** View two notes side-by-side, or pair your notebook with Split-Screen AI (your own Gemini / OpenRouter / OpenAI-compatible API key encrypted in Android Keystore, or embedded Web AI). 100% opt-in.
- **Global Instant Search:** Search across note titles, PDFs, audio transcripts, and on-device handwriting recognition (ML Kit Digital Ink) with source filters.
- **Encrypted Backups & Biometric Lock:** Export full `.vgbackup` archives with optional AES-256 encryption, schedule automatic SAF folder backups or WebDAV sync (Nextcloud, Koofr, etc.), and lock the app or individual notebooks with Biometrics/PIN + `FLAG_SECURE`.

## Installation

### Requirements
- **Android 13 (API 33) or newer**
- **64-bit ARM (`arm64-v8a`) tablet** (600dp+ screen; designed specifically for tablets)

### Option 1 — Direct APK (GitHub Releases)
1. Download the latest `VGnotes-v*-arm64.apk` from [**GitHub Releases**](https://github.com/pacale/vgnotes/releases).
2. *(Optional)* Verify the file checksum against `SHA256SUMS.txt` and certificate fingerprint (`93c2cfdaf0c75de63b8a93d54ed4a2700bb40a56005cf7efb123fcca693465cc`).
3. Open the APK on your tablet and allow installing from your browser/files app.
4. VGnotes includes an optional built-in **Update Checker** (*Settings → About*) that notifies you when a new GitHub Release is available.

### Option 2 — Automatic Updates with [Obtainium](https://obtainium.imranr.dev/)
1. Open **Obtainium** → **Add App**.
2. Paste: `https://github.com/pacale/vgnotes`
3. Enable **Include prereleases** while VGnotes is in public beta, then tap **Add**.

## Build from Source

```bash
git clone https://github.com/pacale/vgnotes.git
cd vgnotes
./gradlew testDebugUnitTest :app:assembleDebug
```

To build a signed release APK, copy `keystore.properties.example` to `keystore.properties` (gitignored) and point it to your own keystore, then run:

```bash
./gradlew :app:assembleRelease
```

## Privacy & Security

VGnotes is **100% local-first** with **zero analytics, zero ads, and zero mandatory accounts**.
Network access happens only for optional features you control (GitHub Releases update check, offline ASR/HWR model downloads, your own WebDAV server, or opt-in BYOK AI Studio). See [PRIVACY.md](PRIVACY.md) and [SECURITY.md](SECURITY.md).

## Support the Project

VGnotes is free and open-source software built independently by **pacale**.
If it helps you study or work, you can support ongoing development by starring the repository, reporting tablet/stylus feedback, or contributing a pull request.

## License & Trademark

- Source code is licensed under the **[GNU General Public License v3.0 (GPLv3)](LICENSE)** — Copyright © 2026 **pacale**.
- The **VGnotes** name, logo, and `com.vgnotes.app` package ID are reserved for official builds by **pacale** — see [TRADEMARK.md](TRADEMARK.md).

---

## Italiano

**VGnotes** (*Very Good Notes*) è un'app open-source per prendere appunti su **tablet Android (Android 13+, `arm64-v8a`)**: inchiostro nativo a bassa latenza con pressione/inclinazione, Pen Box flottante, annotazione PDF e PPTX offline, audio sincronizzato ai tratti con trascrizione 100% offline, ricerca globale (anche nel manoscritto), Split Screen con AI Studio opzionale (BYOK), backup cifrati AES-256 / WebDAV e blocco biometrico.

- **Download APK:** [GitHub Releases](https://github.com/pacale/vgnotes/releases) (oppure via **Obtainium** aggiungendo `https://github.com/pacale/vgnotes` con pre-release attive).
- **Sito ufficiale:** [pacale.github.io/vgnotes](https://pacale.github.io/vgnotes/)
- **Privacy:** 100% locale, nessun account, nessuna telemetria ([PRIVACY.md](PRIVACY.md)).
