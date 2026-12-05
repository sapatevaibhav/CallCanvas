# CallCanvas

<img alt="CallCanvas icon" src="graphics/icon.png" width="120" />

**CallCanvas** (`com.ekaai.callcanvas`, v0.1.0) is an open-source Android phone app where you design how each incoming call looks. Built on top of [Fossify Phone](https://github.com/FossifyOrg/Phone) `1.11.1`, it pairs an everyday dialer with a full visual call-screen designer and per-contact incoming call themes.

---

## Screenshots

| Drawing Screen | Visual Canvas Editor | Screens & Presets Hub |
| :---: | :---: | :---: |
| <img alt="Draw Screen" src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width="220" /> | <img alt="Visual Canvas Editor" src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width="220" /> | <img alt="Screens and Presets Hub" src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="220" /> |

| Background Screen | Stickers | Dialpad & Search |
| :---: | :---: | :---: |
| <img alt="Background Screen" src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg" width="220" /> | <img alt="Stickers" src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.jpg" width="220" /> | <img alt="Dialpad and Search" src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.jpg" width="220" /> |

---

## Features

### Everyday Dialer & Contacts
* Reordered home tabs: **Call history → Favourites → Contacts → Screens**.
* Full dialer functionality from Fossify Phone: call log, speed dial, favourites, contacts, dual-SIM handling, Bluetooth/speaker audio routing, conference calls, and number blocking.
* Android 12+ **`Notification.CallStyle`** incoming call notifications with `setFullScreenIntent` and optional *"Always display incoming calls on full screen"* toggle in Settings.

### Call Screen Designer (`Screens` tab)
* **5 built-in presets** (*Classic*, *Slide*, *Rise*, *Minimal*, *Stack*) plus **My designs** shown first once custom screens are created.
* **Full-screen interactive canvas editor** with move, resize, rotate, zoom/pan, alignment snap guides, safe-area guides, layer ordering, lock/hide, duplicate, and 100-step undo/redo.
* **10 element types**: static text, dynamic `CallerName`, `PhoneNumber`, and `ContactPhoto` (with circle/rounded/square clip & border), images, stickers, geometric shapes, freehand drawings (with eraser), `CallButton`, and horizontal/vertical `SwipeControl` sliders.
* **Safety validation on save** (`DesignValidator`) guarantees interactive controls remain readable and every screen retains working `ANSWER` and `REJECT` actions.

### Media, Stickers & Performance
* **Multi-format media store**: imports PNG, JPEG, WebP (static & animated), GIF, BMP, HEIC/HEIF, and AVIF into private app storage with reference-counted cleanup.
* **Online sticker search**: optional GIF-free sticker browsing and search via StickerAPI (`stickerapi.sbs`), caching selected stickers locally so live incoming calls work offline.
* **Per-contact & global assignment**: assign a screen to an individual contact (from the **Screens** popup or multi-select in **Contacts**) or set a default screen for all callers.
* **Zero-jank incoming call preload**: `CallService` preloads the resolved design and assets in parallel (`600 ms` budget) and falls back gracefully to the standard dialer screen on timeout, call waiting, or conference calls.

### Privacy & Design
* **No accounts, no ads, no analytics/tracking** (`dependenciesInfo { includeInApk = false }`).
* Contacts, call history, photos, and call-screen designs stay on-device; `INTERNET` permission is used only when you browse or download online stickers.
* Default **Goeist** typography with automatic system-font fallback for uncovered scripts.

---

## Architecture

* **`org.fossify.phone.*`**: Inherited dialer, call log, contacts, and call management with minimal integration hooks (`MainActivity`, `CallService`, `CallActivity`, `ContactsAdapter`, `CallNotificationManager`, `SettingsActivity`).
* **`com.ekaai.callcanvas.*`**: All new CallCanvas modules — `design` (versioned JSON schema, validator, presets), `data` (`callcanvas.db` Room persistence), `assets` (managed local assets & online stickers), `editor` (visual canvas), `library` (Screens hub & preview), `render` (shared `CallScreenView` for editor, thumbnails, preview, and live calls), `contacts`, `call`, and `about`.
* **`third_party/fossify-commons`**: Fossify Commons `7.1.3` included as a Gradle composite build with documented local patches in [`CALLCANVAS_PATCHES.md`](third_party/fossify-commons/CALLCANVAS_PATCHES.md).

---

## Building & Testing

**Requirements:** JDK 17 and Android SDK (compile/target SDK 36, min SDK 26).

### Release Signing
Copy [`keystore.properties_sample`](keystore.properties_sample) to `keystore.properties` in the project root (ignored by Git) with your keystore path, alias, and passwords.

### Build Commands
```bash
# Debug APK (app/build/outputs/apk/foss/debug/)
./gradlew :app:assembleFossDebug

# Signed fat/universal release APK (app/build/outputs/apk/foss/release/)
./gradlew :app:assembleFossRelease

# Signed per-ABI split release APKs: armeabi-v7a, arm64-v8a, x86, x86_64
./gradlew :app:assembleFossSplitRelease

# Signed Android App Bundle for Google Play (app/build/outputs/bundle/gplayRelease/)
./gradlew :app:bundleGplayRelease
```

### Checks & Tests
```bash
./gradlew :app:testFossDebugUnitTest           # JVM unit tests
./gradlew :app:detekt                          # Kotlin static analysis
./gradlew :app:lintFossDebug                   # Android Lint
./gradlew :app:connectedFossDebugAndroidTest   # Instrumented tests on a device/emulator
```

### Release Verification (`0.1.0`)
* `callcanvas-1-foss-release.apk` (fat APK) SHA-256: `5028463204533668c0cb0970acab5d06357abd5bf425fbcf4e0d890b6b6e26b7` — [VirusTotal Report](https://www.virustotal.com/gui/file/5028463204533668c0cb0970acab5d06357abd5bf425fbcf4e0d890b6b6e26b7)

---

## Credits, Support & Licence

* Based on [Fossify Phone](https://github.com/FossifyOrg/Phone) (`1.11.1`) and [Fossify Commons](https://github.com/FossifyOrg/Commons) (`7.1.3`), continuing [Simple Dialer](https://github.com/SimpleMobileTools/Simple-Dialer) by Simple Mobile Tools. Detailed CallCanvas modifications are documented in [`NOTICE.md`](NOTICE.md) and [`PROJECT_STATUS.md`](PROJECT_STATUS.md).
* **Goeist** font by Aniket Pawar (Shadcn Labs), derived from Geist — [SIL Open Font License 1.1](third_party/goeist-font/OFL.txt).
* Interface icons & local stickers (`cc_ic_*`, `cc_sticker_*`) use path data from Google Material Icons and Material Design Icons (Apache License 2.0).
* Online sticker search powered by StickerAPI (`stickerapi.sbs`).
* Bug reports & support: [GitHub Issues](https://github.com/sapatevaibhav/CallCanvas/issues) · `contact@ekaai.tech` · [ekaai.tech](https://ekaai.tech)
* Source code: [github.com/sapatevaibhav/CallCanvas](https://github.com/sapatevaibhav/CallCanvas)

CallCanvas is licensed under the **[GNU General Public License v3.0](LICENSE)**.
