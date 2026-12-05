# CallCanvas project status

Last updated: 2026-12-05

## Milestones

| Milestone | State |
| --- | --- |
| M0 Repository audit and rebranding | Done |
| M1 Dialer foundation | In progress (real call verification still needed across OEMs) |
| M2 Design engine | Done |
| M3 Basic visual editor | Done |
| M4 Advanced visual editor | Done |
| M5 Contact-specific integration | Done |
| M6 Stabilisation and release | In progress (R8 release APK/AAB & split APKs signed; Play graphic assets pending) |

## Current state

The app is Fossify Phone 1.11.1 rebranded as CallCanvas (`com.ekaai.callcanvas`, version `0.1.0`, `versionCode 1`). The home tabs are ordered **Call history → Favourites → Contacts → Screens**. Sprint 1 + polish added a call screen designer (`callcanvas.db`), 5 presets (*Classic*, *Slide*, *Rise*, *Minimal*, *Stack*), a visual editor (`EditorState` with 100-step undo/redo and element duplication), multi-format media (`PNG`, `JPEG`, static/animated `WebP`, `GIF`, `BMP`, `HEIC`/`HEIF`, `AVIF`), optional GIF-free online sticker search (`StickerAPI`), freehand drawing, contact-specific & default "all callers" screen assignment, Android 12+ `Notification.CallStyle.forIncomingCall` notifications, custom `AboutActivity` with `contact@ekaai.tech` issue reporting, and signed `fossRelease` / `gplayRelease` / split release builds.

## Sprint 1 architecture (M2 to M5)

`Editor -> DesignDocument -> DesignRepository -> DesignValidator -> CallScreenView -> CustomIncomingScreen`

| Package (`com.ekaai.callcanvas`) | Contents |
| --- | --- |
| `design` | `DesignDocument`, `DesignElement`, typed `ElementContent` (text, caller name, number, photo, image, sticker, drawing, shape, call button, swipe control), `DesignJson` (kotlinx serialization plus schema migrations), `DesignValidator`, `PresetLibrary` |
| `data` | Room `CallCanvasDatabase` (designs, contact assignments, assets, design to asset references), DAOs, `DesignRepository` with an in-memory cache |
| `assets` | `AssetRepository`: Photo Picker imports & cached online stickers copied to `files/callcanvas/assets/{images,stickers,animations}` (`PNG`, `JPEG`, static/animated `WebP`, `GIF`, `BMP`, `HEIC`/`HEIF`, `AVIF`), missing file detection, reference-safe cleanup; `OnlineStickerRepository` (`stickerapi.sbs`, excluding GIFs) |
| `render` | `CallScreenView` (shared renderer), element views, `ElementRenderer`, `AssetLoader` (Glide), `SwipeTracker`, `CallActionHandler`, `DynamicValues` |
| `editor` | `EditorState` (undo, redo, layers), `Geometry`, `Snapper`, `EditorCanvasView`, properties panel, layer, sticker (Saved + Online) and picker sheets, crop view, `DesignEditorActivity` |
| `library` | `DesignLibraryActivity` (design management and per-contact assignment), `CallScreenPreviewActivity` |
| `contacts` | `PhoneNumbers` (libphonenumber), `ContactDesignResolver`, contacts provider adapters, `CallCanvasPrefs` |
| `call` | `IncomingDesignLoader`, `DynamicValueResolver`, `CustomIncomingScreen` |

Key behaviours:

- Coordinates are normalised (0 to 1) with rotation around the frame centre. Text size is a fraction of the canvas
  width and shrinks to fit its frame. Circles stay round on any aspect ratio.
- The renderer has four modes: editor (nothing interactive), preview (controls report only), live and thumbnail
  (static). Decorative views never take touches, so a sticker drawn over a button does not block it. Call controls
  get at least a 48dp touch target.
- The validator never throws. It clamps values, drops elements with missing assets, unhides call controls, caps
  element and point counts and adds default answer or decline buttons if a design could not handle a call.
- Presets are read-only. Opening one in the editor works on a copy, and `DesignRepository.save` stores preset ids as
  new designs. Presets can also be assigned directly.
- Editing a design that other contacts use asks first: edit for all, or duplicate and edit.
- Deleting a design deletes its assignments in the same transaction. Assets are deleted only when no saved design
  references them, after a 24 hour grace period for unsaved editor work.
- Incoming flow: `CallService.onCallAdded` preloads the design for incoming calls. `CallActivity` asks
  `CustomIncomingScreen` to show it over the original UI when a single call is ringing. Resolution order: contact
  lookup key, then stored normalised numbers for the same person, then the "all callers" design, then the standard
  screen. If loading fails or takes longer than 600 ms the standard screen is shown. Answer and decline call the
  activity's existing `acceptCall` and `endCall`, so Telecom handling is unchanged. Call waiting and conferences keep
  the standard UI.
- The swipe control is gesture driven: the touch must start on the handle, the action fires only when released past
  the threshold, and cancel or drifting off the track springs back. TalkBack sees two virtual buttons instead.

## Sprint 1 decisions

- **Design JSON lives in Room**, not in `files/callcanvas/designs/`. One transaction covers the design, its asset
  references and assignment clean-up, which keeps shared designs consistent. The JSON carries its own
  `schemaVersion` with a migration chain in `DesignJson`; the Room schema is exported to `app/schemas`.
- **Drawings are vector strokes inside the document**, so they stay editable and undoable. Eraser strokes clear
  pixels in an offscreen layer. No `assets/drawings` folder is needed.
- **Library thumbnails are rendered live** by `CallScreenView` in thumbnail mode instead of stored PNGs, so they
  always match. Imported asset thumbnails come from Glide.
- **The custom screen is an overlay inside `CallActivity`**, not a new activity, so lock screen flags, wake locks,
  proximity sensor and notification handling stay as they were.
- **Assignment target**: contacts from the system contacts provider. Contacts stored only in the Commons private
  contacts database have no lookup key and cannot get a custom screen yet.

## Architecture as found (M0 audit)

- Single `app` module, View-based UI with view binding, Kotlin. minSdk 26, target and compile SDK 36, AGP 9.4.1.
- Flavours `foss` and `gplay` differ only in two boolean resources.
- Telecom: `services/CallService` is the `InCallService` (`IN_CALL_SERVICE_UI`). It forwards calls to
  `helpers/CallManager`, a static singleton holding the call list and listeners. `CallActivity` is the incoming and
  ongoing call UI. `CallNotificationManager` posts the call notification (using Android 12+
  `Notification.CallStyle.forIncomingCall` with `setFullScreenIntent` for high-priority ringing calls, or
  `DecoratedCustomViewStyle` for older APIs / ongoing / low-priority states). `receivers/CallActionReceiver` handles
  notification decline and fallback answer actions. `SimpleCallScreeningService` implements number blocking.
- Default dialer: `MainActivity` and `DialpadActivity` request `RoleManager.ROLE_DIALER` through Commons.
  `DialpadActivity` handles `ACTION_DIAL`, `DialerActivity` handles `ACTION_CALL`.
- Shared UI, theming, settings storage, About, colour customisation and blocked numbers come from Fossify Commons.
- No unit or instrumented tests existed.

## Important decisions

- **Application ID changed, Kotlin namespace kept.** `applicationId` is `com.ekaai.callcanvas`. The R/BuildConfig
  namespace and Kotlin packages stay `org.fossify.phone` (`APP_NAMESPACE` in `gradle.properties`) so upstream fixes
  merge cleanly. New CallCanvas code goes in `com.ekaai.callcanvas`.
- **Fossify Commons is vendored** in `third_party/fossify-commons` as a composite build. The published library checks
  for `org.fossify.*` package names. Without patches the renamed app would never request the dialer role, would crash
  on blocked number queries and would show a "fake app" warning. Patches are listed in
  `third_party/fossify-commons/CALLCANVAS_PATCHES.md`.
- **Typography goes through the Commons font pipeline.** `CallCanvasApp` registers Goeist as the Commons default
  font, which Commons applies to inflated views, toolbars, dialogs and Compose screens. A theme attribute alone would
  be overridden by Material 3 text appearances and by Commons' runtime theme switching. Text weights from text
  appearances are preserved. Users can still pick the system font, monospace or a custom file.
- **Launcher icon aliases use fully qualified names** (`com.ekaai.callcanvas.activities.SplashActivity.*`) because
  Commons derives them from the application ID. Deep Purple is the default icon colour.

## Sprint 1 definition of done

| Item | State |
| --- | --- |
| Versioned design engine | Done (`schemaVersion`, migration chain, tested) |
| Room persistence and migrations | Done (new `callcanvas.db` v1, schema exported, dialer data untouched) |
| Five editable built-in presets | Done: Classic, Slide, Rise, Minimal, Stack |
| Classic green and red circular controls | Done (Classic) |
| Horizontal swipe preset | Done (Slide), gesture driven |
| Vertical swipe preset | Done (Rise), gesture driven |
| Alternative OEM-inspired presets | Done (Minimal, Stack) |
| Blank canvas editor | Done |
| Drag, resize and rotation | Done, with snapping, guides, zoom and pan; checked on device |
| Layers and undo/redo | Done |
| Text and typography | Done: six font families, size, weight, colour, alignment, spacing, line height, shadow, outline |
| Image import and cropping | Done: Photo Picker, crop, flip, fit or fill, corner radius |
| Stickers and shapes | Done: built-in stickers, imported stickers, GIF-free online StickerAPI search, six shapes |
| Freehand drawing | Done: brush, colour, size, eraser, editable strokes |
| Animated & modern formats | Done: PNG, JPEG, static & animated WebP, GIF, BMP, HEIC/HEIF, AVIF through Glide/AnimatedImageDrawable (max 4 animating at once) |
| Editable answer and decline controls | Done; minimum size enforced; last answer or decline cannot be deleted or hidden |
| Shared editor and incoming call renderer | Done (`CallScreenView`) |
| Contact-specific assignments | Done (Contacts > long press > Custom call screen) |
| Shared design reuse | Done, with a prompt before editing a shared design |
| Caller resolution | Done and unit tested; not yet run against real calls |
| Default fallback | Done: "all callers" design, then the standard screen |
| Incoming call integration | Implemented; **not verified with a real call** |
| Automated tests | 91 JVM tests across 12 test suites, 37 instrumented tests |
| Existing dialer functionality preserved | Call code paths unchanged apart from the overlay; needs real call checks |
| Build, lint and Detekt verified | Done |

## Tests executed

Device: Xiaomi M2010J19SG, Android 16 (API 36), AOSP-based custom ROM, system "Bold text" enabled.

| Check | Result |
| --- | --- |
| Baseline `assembleFossDebug lintFossDebug` before changes | Pass. Lint: 9 warnings. No tests existed |
| `assembleFossDebug`, `assembleGplayDebug`, `assembleFossRelease` (R8) | Pass |
| `lintFossDebug` | Pass. 23 warnings, see known issues |
| `detekt` | Pass |
| `connectedFossDebugAndroidTest` (`FontFallbackTest`, 8 tests) | 8 passed |
| Manual on device: launch, default dialer role prompt, About, licence dialog, font picker | Works |

`FontFallbackTest` checks that Latin text renders with Goeist, that Devanagari and Urdu words render pixel-identical
to the system default font at weights 400 and 700, that glyph coverage matches the system font cluster by cluster,
that mixed English, Devanagari and Urdu text is not clipped in a `TextView` and that the Commons font pipeline returns
Goeist.

Not tested yet: any real incoming or outgoing call, lock screen, multi-SIM, Bluetooth, other devices.

### Sprint 1 (2026-12-04, same phone)

| Check | Result |
| --- | --- |
| `testFossDebugUnitTest` | 86 passed: serialization, migrations, validator, presets, editor state, geometry, snapping, swipe gestures, number matching, contact resolution, dynamic values |
| `connectedFossDebugAndroidTest` | 37 passed: 11 repository (CRUD, duplication, assignments, shared designs, deletion, asset references, corrupt rows, cached retrieval under 100 ms, Room schema), 6 asset (PNG, GIF, downscaling, rejection, reference-safe cleanup, missing files), 12 renderer (all presets, repositioned buttons, decorations over controls, touch target, editor mode inert, horizontal and vertical swipes with real touch events, incomplete and cancelled swipes, single trigger, invalid design fallback, missing assets, render under 300 ms), 8 font |
| `detekt` | Pass |
| `lintFossDebug` | Pass, no errors. New warnings are missing translations for the new English strings plus minor `UseKtx` and `DrawAllocation` hints |
| `assembleFossDebug`, `assembleGplayDebug`, `assembleFossRelease` (R8) | Pass. The release APK was built but not installed |
| Manual on device | Design library, preset thumbnails, editor (select, drag, resize to the control minimum, text panel, Call sheet), save, full screen preview, tapping a repositioned Answer button in preview |

The default dialer role and contacts permission were declined on the phone, so the contact flow and incoming calls
were not exercised there. Steps for that are in [`DEVICE_TESTING.md`](DEVICE_TESTING.md).

### Polish & Release Prep (2026-12-05)

| Check | Result |
| --- | --- |
| `testFossDebugUnitTest`, `detekt` (116 files), `lintFossDebug` | Pass (after `CallNotificationManager` `CallStyle` update) |
| Release signing & builds (`app/build/v1`) | Pass: signed `gplayRelease` `.aab`, `fossRelease` fat `.apk` ([VirusTotal](https://www.virustotal.com/gui/file/5028463204533668c0cb0970acab5d06357abd5bf425fbcf4e0d890b6b6e26b7)), `arm64-v8a` & `armeabi-v7a` split `.apk`s verified |
| Manual on device (`1272x2772`) | Visual editor, Draw tool strokes, online stickers, Screens hub, About report & footer verified |

## Known issues

- New About strings are English only (lint `MissingTranslation`).
- Only upright Goeist weights 400 to 700 are bundled. Italic text uses synthetic slant.
- Space characters in non-Latin text come from Goeist, so word spacing in Devanagari or Urdu text can differ by about
  1px from the system font. Glyphs themselves are identical.
- Commons Compose screens start from a hard-coded green colour scheme before applying the user colour.
- Primary-coloured section labels have low contrast on the dark theme (same as upstream).
- `.github` workflows, `CODEOWNERS`, issue templates, `.fossify/release-marker.txt` and the Fastfile lanes
  (`fastlane-plugin-fossify`) still target Fossify's infrastructure.
- Store icon (`512x512` `fastlane/metadata/android/en-US/images/icon.png`), phone screenshots (`1.jpg`–`6.jpg` in `fastlane/metadata/android/en-US/images/phoneScreenshots/`), and fastlane text metadata are updated; the `1024x500` feature graphic and Privacy Policy URL on `ekaai.tech` remain pending.
- Glide uses its default 250 MB disk cache cap when browsing online stickers; tightening the cache cap and sweeping
  interrupted temp files is tracked for M6.
- Commons still mentions Fossify in features that really are Fossify ecosystem features (global theme sharing,
  Fossify Thank You) and in its FAQ strings.
- No public CallCanvas source URL yet. GPL-3.0 requires offering source with any binary distribution.
- Permissions are largely from Fossify Phone (`INTERNET` added for optional online stickers) and remain slated for final audit in M6.
- `CallActivity` uses deprecated lock-screen window flags and `FULL_WAKE_LOCK` (review in M1).

- Sprint 1 strings, preset texts ("Incoming call", "Answer", "Decline") and preset names are English only.
- The editor and preview are portrait only.
- Contacts that exist only in the Commons private contacts store cannot be assigned a design.
- Editing a design from a contact's Custom call screen assigns the saved design to that contact.
- Release (R8) build not run on a device yet; serialization and Room keep rules rely on library defaults.
- The 600 ms load budget is a guess; a cold process may exceed it and show the standard screen for that call.

## Outstanding work

Sprint 1 follow-up: run [`DEVICE_TESTING.md`](DEVICE_TESTING.md) on a phone where CallCanvas may be the default
dialer, including lock screen, screen off, process death, call waiting and TalkBack. Install and smoke test the R8
release build.

M1: verify default dialer registration, incoming and outgoing calls, answer and reject, lock screen and screen-off
behaviour, multiple calls, multi-SIM and audio routing on real devices before changing call code.
