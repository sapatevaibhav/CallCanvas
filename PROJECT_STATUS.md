# CallCanvas project status

Last updated: 2026-12-04

## Milestones

| Milestone | State |
| --- | --- |
| M0 Repository audit and rebranding | Done |
| M1 Dialer foundation | Next |
| M2 Design engine | Not started |
| M3 Basic visual editor | Not started |
| M4 Advanced visual editor | Not started |
| M5 Contact-specific integration | Not started |
| M6 Stabilisation and release | Not started |

## Current state

The app is Fossify Phone 1.11.1 rebranded as CallCanvas (`com.ekaai.callcanvas`, version 0.1.0). Dialer behaviour is
unchanged from Fossify Phone. No design editor or custom call screen exists yet.

## Architecture as found (M0 audit)

- Single `app` module, View-based UI with view binding, Kotlin. minSdk 26, target and compile SDK 36, AGP 9.4.1.
- Flavours `foss` and `gplay` differ only in two boolean resources.
- Telecom: `services/CallService` is the `InCallService` (`IN_CALL_SERVICE_UI`). It forwards calls to
  `helpers/CallManager`, a static singleton holding the call list and listeners. `CallActivity` is the incoming and
  ongoing call UI. `CallNotificationManager` posts the call notification and decides between full-screen intent and a
  direct activity start. `receivers/CallActionReceiver` handles notification answer and decline.
  `SimpleCallScreeningService` implements number blocking.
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

## Known issues

- New About strings are English only (lint `MissingTranslation`).
- Only upright Goeist weights 400 to 700 are bundled. Italic text uses synthetic slant.
- Space characters in non-Latin text come from Goeist, so word spacing in Devanagari or Urdu text can differ by about
  1px from the system font. Glyphs themselves are identical.
- Commons Compose screens start from a hard-coded green colour scheme before applying the user colour.
- Primary-coloured section labels have low contrast on the dark theme (same as upstream).
- `.github` workflows, `CODEOWNERS`, issue templates, `.fossify/release-marker.txt` and the Fastfile lanes
  (`fastlane-plugin-fossify`) still target Fossify's infrastructure.
- Store screenshots and the feature graphic were removed and need to be recreated.
- Commons still mentions Fossify in features that really are Fossify ecosystem features (global theme sharing,
  Fossify Thank You) and in its FAQ strings.
- No public CallCanvas source URL yet. GPL-3.0 requires offering source with any binary distribution.
- Permissions are unchanged from Fossify Phone and have not been audited (planned for M6).
- `CallActivity` uses deprecated lock-screen window flags and `FULL_WAKE_LOCK` (review in M1).

## Outstanding work

M1: verify default dialer registration, incoming and outgoing calls, answer and reject, lock screen and screen-off
behaviour, multiple calls, multi-SIM and audio routing on real devices before changing call code.
