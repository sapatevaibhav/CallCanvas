# Notice

CallCanvas is a modified version of [Fossify Phone](https://github.com/FossifyOrg/Phone), which continues
[Simple Dialer](https://github.com/SimpleMobileTools/Simple-Dialer) by Simple Mobile Tools. All credit for the
original dialer belongs to the authors and contributors of those projects. Their history is preserved in this
repository's Git log.

CallCanvas is distributed under the GNU General Public License v3.0, the same licence as the original work. See
[`LICENSE`](LICENSE).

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

## Third-party assets

- Goeist font by Aniket Pawar (Shadcn Labs), derived from Geist by Vercel and basement.studio. SIL Open Font
  License 1.1. See [`third_party/goeist-font`](third_party/goeist-font).
- Library licences are listed in the app under About > Third-party licences.
