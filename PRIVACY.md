# Privacy Policy — VGnotes

*Last updated: December 2026*

**VGnotes** is designed from the ground up as a **100% local-first, offline-first** Android tablet note-taking app.

## 1. Zero Telemetry & Zero Accounts

- VGnotes does **not** require an account or sign-in.
- VGnotes does **not** include advertising SDKs, analytics, crash trackers, or third-party telemetry.
- All notebooks, pages, handwriting strokes, PDFs, audio recordings, transcripts, and search indexes remain strictly on your device.

## 2. Optional Network Features (Explicitly User-Controlled)

VGnotes only accesses the internet when you use or keep enabled one of these optional features:

| Feature | Default | Endpoint / Destination | What is sent |
|---|---|---|---|
| **Update Checker** | On (toggleable in *Settings → About*) | `api.github.com/repos/pacale/vgnotes/releases` | Standard HTTPS GET request with `User-Agent: VGnotes/<version>`. No personal data, no device IDs, no analytics. |
| **Offline ASR & HWR Model Downloads** | User-initiated only | Official Hugging Face / ML Kit model mirrors | Model download requests only when you tap *Download*. Once downloaded, transcription and handwriting recognition run 100% offline. |
| **WebDAV Cloud Backup** | Off (opt-in) | Your own WebDAV server (e.g. Nextcloud, Koofr) | Encrypted `.vgbackup` archives only when you configure and trigger sync. Credentials are encrypted locally using Android Keystore (AES-256-GCM). |
| **AI Studio (BYOK / Web AI)** | Off (opt-in, requires explicit consent) | Your chosen AI provider (Gemini, OpenRouter, OpenAI-compatible endpoint, or embedded Web AI) | Only the text/page snapshot you explicitly send when invoking an AI tool. API keys are stored encrypted locally via Android Keystore and never exported in backups. |

## 3. Permissions

- **Microphone (`RECORD_AUDIO`)**: Requested only when you start recording synced lecture audio inside a note.
- **Biometrics (`USE_BIOMETRIC`)**: Used exclusively locally to lock/unlock the app or individual protected notebooks/notes, with `FLAG_SECURE` screen protection.
- **Storage / Document Picker (SAF)**: Used only for files and backup folders you explicitly select via the Android system picker.

## 4. Data Export & Deletion

Because all data is stored locally on your tablet, you have full ownership at all times: export individual notes (`.vgdoc`, vector PDF), export full encrypted backups (`.vgbackup`), or delete everything instantly by uninstalling the app.

## 5. Contact

Questions or privacy reports can be opened on [GitHub Issues](https://github.com/pacale/vgnotes/issues).
