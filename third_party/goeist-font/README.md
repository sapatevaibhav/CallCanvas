# Goeist font

CallCanvas uses Goeist Sans as its primary UI font.

- Source: https://github.com/shadcn-labs/goeist-font
- Commit: `085f5090d43813e72304b712f6ab8e0630007520`
- Author: Aniket Pawar (Shadcn Labs), derived from Geist by Vercel and basement.studio
- Licence: SIL Open Font License 1.1, see `OFL.txt`

Bundled files (unmodified, renamed for Android resource naming) in `app/src/main/res/font/`:

| Resource | Source file | Weight |
| --- | --- | --- |
| `goeist_regular.ttf` | `fonts/Goeist/ttf/Goeist-Regular.ttf` | 400 |
| `goeist_medium.ttf` | `fonts/Goeist/ttf/Goeist-Medium.ttf` | 500 |
| `goeist_semibold.ttf` | `fonts/Goeist/ttf/Goeist-SemiBold.ttf` | 600 |
| `goeist_bold.ttf` | `fonts/Goeist/ttf/Goeist-Bold.ttf` | 700 |

Goeist covers Latin and most Cyrillic only. It has no Greek beyond a few symbols and no Arabic, Urdu, Devanagari or CJK glyphs. Those characters fall back to the Android system fonts, the same fonts the original Fossify Phone used.

`app/src/main/res/raw/goeist_ofl.txt` is a copy of `OFL.txt` shown in the app's About screen.
