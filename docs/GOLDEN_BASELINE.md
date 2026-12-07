# SounDo Golden Baseline

This baseline records the APK that was confirmed as the current device build
before project cleanup on 2026-09-09.

## Device APK

| Field | Value |
| --- | --- |
| Package | `com.gxbriel.soundo` |
| Variant | `debug` |
| Version name | `1.1` |
| Version code | `2` |
| APK path | `app/build/outputs/apk/debug/app-debug.apk` |
| APK size | `181669693` bytes |
| APK SHA-256 | `39D0504FC5144F2FFE9325858C21DDF78E1FBB9D59A9CF39B9A2F95C609AA859` |
| APK file timestamp | `2026-09-09 03:44:10 +03:00` |
| Device package update time | `2026-09-09 03:51:31` |
| Device | `OUKITELS11526013` |
| Device package state | `DEBUGGABLE`, `versionName=1.1`, `versionCode=2` |

The APK hash was verified against a copy pulled from the installed package on
the device. The root-level `SounDo-v1.1.apk` has a different size and hash and
is not part of this baseline.

## Cleanup result

The cleanup was limited to proven root-level QA/generated artifacts. It did
not delete `app/build/`, source code, native/runtime assets, signing files, or
the saved device APK location.

- Root-level files before cleanup: `207`
- Root-level files after cleanup: `33`
- Root-level artifacts removed: `174`
- Root-level artifact bytes removed: `267.9 MB`
- Project size after cleanup and rebuild, excluding `.git`:
  `2828901346` bytes (`2.635 GB`)

The remaining root files are project documentation, Gradle/build
configuration, signing configuration, wrapper files, and one upstream source
reference. The separate root `build/` directory contains recovered/decompiled
research material and was retained because it is not proven to be disposable
build cache.

## Pre-cleanup size

Project size excluding `.git`: `3034.9 MB` (`2.964 GB`).

Largest non-Git directories before cleanup:

| Path | Size |
| --- | ---: |
| `app/` | `1471.6 MB` |
| `app/build/` | `1436.9 MB` |
| `_research/` | `766.8 MB` |
| `build/` | `439.0 MB` |
| `device-logs/` | `55.2 MB` |
| `.gradle/` | `34.0 MB` |

## Source/build inventory

- Main functional source: `app/src/main/`
- Debug-only source: `app/src/debug/`, currently only a diagnostic activity
- Release-only source: absent
- Test source: `app/src/test/` and `app/src/androidTest/`
- Build types: `debug`, `release`
- Product flavors: none
- Native source/assets, Room schemas, signing configuration, Gradle wrapper,
  and runtime dependencies are retained.

## Final builds

Both variants were rebuilt successfully from the final working tree without
running another cleanup that could remove `app/build/`.

| Variant | APK path | Size | Build timestamp | SHA-256 |
| --- | --- | ---: | --- | --- |
| debug | `app/build/outputs/apk/debug/app-debug.apk` | `181375355` bytes | `2026-09-09 11:44:22 +03:00` | `262A3BBC55A445884E5B495C433E51D0AE893550A1DBC0037D90283E4A87909C` |
| release | `app/build/outputs/apk/release/app-release.apk` | `157636867` bytes | `2026-09-09 11:51:54 +03:00` | `2D72063430855A7C6D4BB00628F4FCDED563F952264FDD6AC283343AFDFDA114` |

## Playback state isolation

- `SoundoApp` no longer collects `PlayerRepository.state`.
- MiniPlayer collects only `currentTrackState`.
- FullscreenPlayer collects `currentTrackState`, `playbackControlsState`,
  and the scoped `playerProgressState`.
- Library rows use `TrackUiModel` presentation values and density-aware
  `48.dp` artwork requests.

## Device smoke test

The final debug APK was installed successfully on `OUKITELS11526013` with
`adb install -r`. The main screen and Library opened correctly; Library showed
`193` tracks with artwork. Playback was enabled and the Library list was
manually swiped for approximately 10 seconds. The post-clear logcat contained
the playback transition but no new `SoundoApp`, `LibraryScreen`, or `TrackRow`
recomposition counter events during the playback-plus-scroll interval.

This is a real-device smoke result, not a Perfetto frame-time proof. A
release/profileable Perfetto run with p50/p90/p95/p99 and missed-frame counts
remains a separate acceptance gate.

## Git handling

Git commits, tags, and Git status are intentionally omitted from this record
because the workspace is being handled without Git/GitHub integration.
