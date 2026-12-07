# Product quality pass — 2026-10-15

Historical report for this pass. Subsequent physical-device verification and the mini-player spacing adjustment are recorded in [the 2026-10-16 addendum](PLAYER_VERIFICATION_2026_10_16.md); the scope limits below describe the earlier run.

The player now uses the available vertical space, while the library and its sheets keep their primary controls reachable during playback. Language selection updates real Android resources rather than only changing the selected label.

## Changes

- Fullscreen artwork adapts to width, usable height and font scale. Controls fill the remaining viewport and scroll when required; status/navigation insets are respected. The persistent morphing artwork and spring gestures are retained.
- The library and artist detail reserve room for both selection actions and the mini player. Bulk deletion captures the selected IDs and shows a confirmation before any file deletion.
- The queue opens fully and gives its scrolling list bounded space, keeping Clear and Close visible with 30 queued items.
- Settings opens fully, supports scrolling and uses radio/switch accessibility roles. Its network subtitle shows a user-facing check timestamp or setup prompt.
- AppCompat per-app locales migrate the existing RU/EN preference, persist picker changes before recreation and synchronize changes from Android app-language settings. Supported locales are declared in the manifest.
- Sorting, counts, favorites, playlist dialogs, queue/sleep controls and settings/storage messages use paired resources. Audio sizes use Android's locale-aware formatter.
- Theme surface levels and tonal tints are explicitly defined for Dark, Light and Mint so sheets/dialogs do not inherit the default purple Material palette.

## Verification environment and data handling

- Android API 36 `medium_phone` emulator, 1080 × 2400, density 420; debug app version 1.1 / versionCode 2.
- App data was backed up before upgrade testing. Both APKs were updated using `adb install -r`; instrumentation was invoked directly without uninstalling or clearing data.
- The selection test creates its own silent WAV in MediaStore and deletes only that owned fixture. The original `Music/SaunDo/QA-Upgrade.wav` remains available.
- System font scale is restored to 1.0 after manual large-text verification; the original English/Mint preferences are preserved.

## Automated results

- `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:testDebugUnitTest`: **BUILD SUCCESSFUL**. Source fingerprints were unchanged during the final build.
- JVM tests: **79 passed**, zero failures, errors or skipped tests.
- Selected Android instrumentation suite: **5 passed**, zero failures, **61.02 s**:
  - `PlayerControlsLayoutTest.trackMetadataChangesKeepControlsInPlace`: stable control bounds across short/long titles and blank artists at normal and compact viewports.
  - `PlayerControlsLayoutTest.smallScreenAndLargeTextKeepEveryControlReachableInAllThemes`: 320 × 480 dp, font scale 1.5, Dark/Light/Mint.
  - `PlayerPlaybackFlowTest.miniPlayerExpansionSeekingAndSpeedControlUseExistingPlaybackSession`: real Media3 queue, expansion/collapse, next/previous, pause, seeking, speed, saved session and mini-player/footer bounds.
  - `SettingsUiRegressionTest.languageSwitchUpdatesRealResourcesAndStorageRemainsReachableAfterRecreation`: actual RU/EN resources, persistence after activity recreation and cancelling storage cleanup.
  - `LibrarySelectionUiRegressionTest.selectionAndQueueActionsStayReachableDuringPlayback`: selection/mini-player geometry in the library and artist detail, cancelling deletion with the file still readable, and a 30-item queue with visible footer actions.
- `git diff --check` on the tracked implementation files passed.

Build/tooling logs for this run are in `C:/Users/yata/AppData/Local/Temp/soundo-product-theme-final-build.log` and `soundo-product-verified-ui-tests.log`. Concurrent builds earlier in the session caused a Kotlin incremental-cache error; the final successful build disabled Kotlin/KSP incremental compilation and did not alter permanent Gradle settings.

## Manual evidence

Screenshots are saved under `C:/Users/yata/.codex/visualizations/2026/10/14/01a13c3b-64b1-7673-aca6-73489d982624/`:

- `soundo-product-player.png`: expanded Mint player using the viewport.
- `soundo-product-library-selection.png`: selection actions and mini player both visible.
- `soundo-product-delete-confirm.png`: file deletion requires confirmation.
- `soundo-product-settings-en.png`: English settings in the Mint palette.
- `soundo-product-settings-dark.png` / `soundo-product-settings-light.png`: sheet surfaces in the other palettes.
- `soundo-product-settings-large.png`: readable settings at system font scale 1.5.

The existing QA track, favorite and `QA-Upgrade-1.1` playlist were checked after the update. The selection-test MediaStore fixture was removed by its own cleanup.

## Scope limits

This pass does not certify release readiness. Download/network/error strings still need localization. Background playback, physical-device release upgrades, Android versions below API 36 and libraries with hundreds or thousands of tracks were not validated by these UI scenarios.

Follow-up from visual review: system status icons need a contrast recheck when switching to Dark while a modal sheet is already open; the open sheet can retain the previous light-theme icon appearance. Singular/plural forms such as “1 tracks” also remain in existing count resources.

The installed physical-device release was not modified. The changes and screenshots refer to the updated debug build on the QA emulator.
