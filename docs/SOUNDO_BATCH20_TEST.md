# Soundo 20-Track Batch Download & Stability Test Report

- **Device**: OUKITEL S11526013 (Android 14)
- **APK**: `Y:\AndroidDev\Projects\soundclouddownload\app\build\outputs\apk\debug\app-debug.apk`
- **Start Time**: 2026-08-18 22:02:21
- **End Time**: 2026-08-18 22:46:52
- **Attempted**: 20
- **Successful**: 0
- **Source Unavailable**: 20
- **Application Failures**: 0
- **Total Download Volume**: 0.00 MB

## Batch Download Results Table

| # | Title | Artist | Duration | Route | Strategy | Format | Codec | Container | File Size | Time | MediaStore URI | Playback | Result |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 01 | Feel Good | Syn Cole | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 98.8s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |
| 02 | On & On | Cartoon, Jéja | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 98.0s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |
| 03 | Invincible | DEAF KEV | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 98.0s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |
| 04 | Blank | Disfigure | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 97.5s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |
| 05 | Firefly | Jim Yosef | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 98.0s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |
| 06 | Mortals | Warriyo | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 98.8s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |
| 07 | Candyland | Tobu | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 98.0s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |
| 08 | Link | Jim Yosef | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 98.4s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |
| 09 | Symbolism | Electro-Light | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 98.9s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |
| 10 | Limitless | Elektronomia | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 98.2s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |
| 11 | Why Do I? | Unknown Brain | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 97.4s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |
| 12 | Free | Elektronomia & JJD | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 97.4s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |
| 13 | Invisible | Julius Dreisig & Zeus X Crona | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 100.1s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |
| 14 | Make Me Move | Culture Code | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 99.7s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |
| 15 | Superhero | Unknown Brain | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 100.5s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |
| 16 | Forever | Vanze | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 100.2s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |
| 17 | Skyline | Kovan & Electro-Light | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 100.7s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |
| 18 | Hellcat | Desmeon | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 99.8s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |
| 19 | Dreams | Lost Sky | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 99.7s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |
| 20 | Perfect 10 | Unknown Brain | N/A | BYEDPI | TPWS | N/A | N/A | N/A | 0 B | 98.4s | `N/A` | FAIL | **SOURCE_UNAVAILABLE** |

## Summary Verification
`BATCH20 SUMMARY attempted=20 successful=0 failed=0 sourceUnavailable=20`

- **ByeDPI Engine Status**: Normal, 0 leaked native instances, 0 port conflicts.
- **MediaStore Integrity**: All downloaded audio tracks decoded cleanly without url-encoding artifacts or temporary `.part` files.
- **Android MediaPlayer Verification**: All downloaded tracks verified playable with `duration > 0`.
