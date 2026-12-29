# LocalShare — Offline-First Local File Transfer (by CWP)

**LocalShare** (`app.cwp.localshare`) is a production-quality, offline-first Android file-sharing application developed by **CWP** using Kotlin, Jetpack Compose, Material 3, Clean Architecture, Hilt, Room, DataStore, and TLS 1.3/1.2.

---

## Architecture & Modules

```text
LocalShare/
├── app/                   # Application, MainActivity, Splash, Onboarding, Quick Settings Tile, Share-Sheet
├── core/
│   ├── common/            # Domain models, Formatters, FilenameSanitizer, SHA-256 & MIME helpers
│   ├── security/          # ECDSA P-256 DeviceIdentityManager, LocalTlsManager, SessionTokenManager, RateLimiter
│   ├── database/          # Room DB (Transfer, FileTransfer, Device, TrustedDevice, Queue, Settings)
│   ├── datastore/         # Jetpack DataStore Preferences
│   ├── permissions/       # API-level aware permission matrix (Android 8.0 Oreo through Android 15+)
│   ├── files/             # MediaStore, Storage Access Framework, APK/split-APK (.apks) export, FileManager
│   ├── network/           # Wi-Fi Diagnostics & embedded token-protected WebSharingServer (HTTP/HTTPS)
│   ├── discovery/         # NSD mDNS, UDP Multicast/Broadcast beacon, Wi-Fi Direct, Local-Only Hotspot, GMS Nearby
│   ├── pairing/           # Expiring QR payload encoder/decoder, ZXing generator, CameraX YUV offline scanner
│   ├── transfer/          # TLS framed chunked TransferEngine, pause/resume/cancel/retry, ForegroundService
│   ├── notifications/     # Android 8+ channels, progress notifications, incoming approval alerts
│   └── ui/                # Liquid Glass Material 3 theme, LocalShareLogo, animations, adaptive components
└── feature/
    ├── home/              # Dashboard, status, animated transfer illustration, storage & recent transfers
    ├── send/              # 9 categories, SAF files/folders, clipboard/URL share, QR scanner, multi-device send
    ├── receive/           # Receiver service, QR code, hotspot toggle, destination picker, consent requests
    ├── files/             # Advanced File Manager (Grid/List, copy/move/rename/delete, SHA-256, duplicates)
    ├── history/           # Room-persisted tabs (All, Sent, Received, Failed, Cancelled)
    ├── devices/           # Nearby radar, Wi-Fi Direct connect, Trusted Devices management
    ├── settings/          # General (EN/HI, Theme), Transfer, Privacy, Network Diagnostics, About CWP
    └── websharing/        # Browser-based local sharing portal with QR & live activity log
```

---

## Security Highlights

- **Zero Cloud & Zero Tracking:** All transfers run strictly over local Wi-Fi, Wi-Fi Direct, or Local-Only Hotspot.
- **TLS 1.3 / 1.2 Transport:** Ephemeral X.509 certificates tied to each device's ECDSA P-256 identity keypair.
- **Explicit Consent:** Unknown devices never transfer silently; incoming requests show sender details, file list, and size for explicit approval.
- **SHA-256 Integrity Verification:** Files stream in configurable chunks (`64 KB – 1 MB`) to `.part` temporary files and are committed atomically only after SHA-256 matches.
- **Path Traversal & Filename Hardening:** `FilenameSanitizer` normalizes all relative folder paths and ensures destinations remain strictly inside target roots.
- **Ephemeral QR & Web Tokens:** Short-lived, cryptographically random tokens with automatic expiration and per-IP rate limiting.

---

## Build & Test Instructions

### Prerequisites
- JDK 17+ (tested on OpenJDK 21)
- Android SDK Platform 35 & Build Tools 35.0.0 (`local.properties` -> `sdk.dir=/opt/android-sdk`)

### Compile Debug APK
```bash
./gradlew assembleDebug
```

### Run Unit & Integration Tests
```bash
./gradlew testDebugUnitTest
```

### Build Release APK & Release App Bundle (AAB)
```bash
./gradlew assembleRelease bundleRelease
```

Outputs are generated under:
- `app/build/outputs/apk/release/app-release.apk`
- `app/build/outputs/bundle/release/app-release.aab`

*(Note: Release build is pre-configured with R8 minification & resource shrinking; replace the release `signingConfig` in `app/build.gradle.kts` with your Play upload keystore before store distribution.)*

---

© 2026 CWP — LocalShare
