# Notice

CallCanvas is a modified version of [Fossify Phone](https://github.com/FossifyOrg/Phone), which continues
[Simple Dialer](https://github.com/SimpleMobileTools/Simple-Dialer) by Simple Mobile Tools. All credit for the
original dialer belongs to the authors and contributors of those projects. CallCanvas is maintained as a standalone
repository seeded from Fossify Phone 1.11.1 (commit `eb1d3859`).

CallCanvas is distributed under the GNU General Public License v3.0, the same licence as the original work. See
[`LICENSE`](LICENSE). Source code is published at [github.com/sapatevaibhav/CallCanvas](https://github.com/sapatevaibhav/CallCanvas).

## Upstream versions

| Component | Version | Location |
| --- | --- | --- |
| Fossify Phone | 1.11.1 (commit `eb1d3859`) | this repository |
| Fossify Commons | 7.1.3 (commit `227e7d3`) | [`third_party/fossify-commons`](third_party/fossify-commons) |

## Modifications by CallCanvas

### 2026-12-04: M0, rebranding and typography

- Application ID changed to `com.ekaai.callcanvas`, version reset to 0.1.0. Kotlin packages of the original code are
  unchanged (`org.fossify.phone`). New code lives in `com.ekaai.callcanvas`.
- New name, launcher icon, adaptive icon, Android 12+ splash, brand colour (Material Deep Purple 700) and store
  listing.
- New About screen with attribution and licences. It replaces the Fossify About screen, which links to Fossify's
  support, donation and social channels.
- Removed the "More Fossify apps" menu item, the "Purchase Fossify Thank You" settings item and the automatic
  rate/donate prompt.
- Goeist is the default UI font, with system font fallback for scripts it does not cover. A "System default" font
  option was added to the colour customisation screen.
- Fossify Commons is included as source with small patches, listed in
  [`third_party/fossify-commons/CALLCANVAS_PATCHES.md`](third_party/fossify-commons/CALLCANVAS_PATCHES.md).
- Added an instrumented test for font fallback.

### 2026-12-04: M2 to M5, call screen designer

- New design engine, Room database (`callcanvas.db`), visual editor, design library, built-in presets, asset storage
  and contact-specific incoming call screens, all in `com.ekaai.callcanvas`.
- Small, commented changes to original files: `CallActivity` and `activity_call.xml` (custom incoming screen shown
  over the original UI), `CallService` (design preloading), `MainActivity` and `menu.xml` (Screens entry),
  `ContactsAdapter` and `cab_contacts.xml` (Custom call screen action).
- Presets are original designs inspired by common Android call screen patterns. They do not reproduce any vendor's
  interface.

### 2026-12-05: Polish, online stickers, notifications & release tooling

- Reordered home tabs to Call history -> Favourites -> Contacts -> Screens (`MainActivity`, `ViewPagerAdapter`,
  `Constants`, `SettingsActivity`, `ManageVisibleTabsDialog`) and placed My designs above presets in the Screens tab.
- Extended `AssetRepository` for WebP (static & animated), HEIC/HEIF, and AVIF assets; added `OnlineStickerRepository`
  (`https://stickerapi.sbs/api`, excluding GIFs) and `INTERNET` manifest permission for optional online sticker
  search with local offline caching.
- Removed copy/paste in the editor (duplicate handles element cloning), added outlined popup icons for screen actions,
  polished the 5 built-in presets with updated template caller names, and updated launcher/adaptive/store icons.
- Upgraded incoming call notifications on Android 12+ (`API 31+`) in `CallNotificationManager` to
  `Notification.CallStyle.forIncomingCall` with direct `CallActivity` Answer intent (`ACTION_ACCEPT_CALL`) while
  preserving `setFullScreenIntent`.
- Added **Report an issue** (`mailto:contact@ekaai.tech`) and `ekaai.tech` footer to `AboutActivity`, plus
  `:app:assembleFossSplitRelease` / `:app:assembleGplaySplitRelease` tasks in `app/build.gradle.kts`.

## Third-party assets

- Goeist font by Aniket Pawar (Shadcn Labs), derived from Geist by Vercel and basement.studio. SIL Open Font
  License 1.1. See [`third_party/goeist-font`](third_party/goeist-font).
- Interface icons and stickers (`cc_ic_*`, `cc_sticker_*` drawables) use path data from Google's Material Icons and
  Material Design Icons, Apache License 2.0.
- Online sticker search and downloads use StickerAPI (`https://stickerapi.sbs/api`).
- Library licences are listed in the app under About > Third-party licences.
