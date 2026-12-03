# CallCanvas patches to Fossify Commons

Source: https://github.com/FossifyOrg/Commons, tag `7.1.3` (commit `227e7d3`), licensed GPL-3.0 (see `LICENSE`).

The app consumes this copy through a Gradle composite build (`includeBuild` in the root `settings.gradle.kts`), which
replaces the `org.fossify:commons` binary.

## Why it is vendored

Commons gates first-party behaviour on `org.fossify.*` package names. With the `com.ekaai.callcanvas` application ID
the published library would:

- report the app as the default dialer even when it is not, so the dialer role is never requested and blocked
  number queries fail with `SecurityException`
- route `ACTION_CALL` to `org.fossify.phone`, which is not installed
- randomly show a "fake version of the app" warning and close the colour picker after 50 launches
- hide dialer options on the blocked numbers screen

## Files removed from the upstream tree

`samples/`, `.github/`, the Gradle wrapper, `jitpack.yml`, `CODEOWNERS` and `CONTRIBUTING.md`. They are not needed to build the library.

## Changes

All code changes are marked with a `CallCanvas patch` comment.

| File | Change |
| --- | --- |
| `settings.gradle.kts` | Only includes `:commons` |
| `gradle/libs.versions.toml` | AGP 9.3.1 to 9.4.1 to match the app (AGP versions must match in one build) |
| `helpers/CallCanvas.kt` | New. `isCallCanvasApp` and `isFossifyOrCallCanvasApp` |
| `activities/BaseSimpleActivity.kt` | Package checks use `isFossifyOrCallCanvasApp` |
| `compose/extensions/ActivityExtensions.kt` | Same, for the fake version check |
| `activities/CustomizationActivity.kt` | Same, for the colour picker. Font picker shows the app default font and a "System default" option |
| `activities/ManageBlockedNumbersActivity.kt` | Dialer options also shown for CallCanvas |
| `extensions/Context.kt` | `isDefaultDialer()` checks the role for CallCanvas. `applyFontToTextView()` keeps the text weight on Android 9+ |
| `extensions/Activity.kt` | `launchCallIntent()` targets CallCanvas's own `DialerActivity` |
| `helpers/Constants.kt` | `FONT_TYPE_SYSTEM` |
| `helpers/FontHelper.kt` | `appDefaultTypeface` and `appDefaultFontLabel` hooks used for `FONT_TYPE_SYSTEM_DEFAULT` |
| `compose/theme/Theme.kt` | Compose typography uses the app default font |

To review the full difference, check out the upstream tag and diff it against this directory.
