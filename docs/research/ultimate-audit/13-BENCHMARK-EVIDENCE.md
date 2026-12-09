# Benchmark evidence and executed checks

## Executed

* Root `origin` confirmed `https://github.com/gxbriel-17/SounDo.git`; default branch `master`.
* Audit checkout `research/ultimate-audit` at `c7d858cf90f1de8a60fc7e92668e72eebf863539`, equal to fetched `origin/master` at audit start; worktree clean before report changes.
* All 30 GitHub upstream repositories cloned locally (shallow); one extra Codeberg waveform clone. Commit/ref inventory was read. Existing incomplete directories were preserved, with separate `-audit` clones used where needed.
* Read source files from SounDo for Media3 service/controller, Room/MediaStore library, download repository and runtime, waveform loader/renderer, Gradle dependency and binary-fetch task. Read selected upstream Kotlin/C source listed in corresponding audit pages.
* Read SounDo `soundo-performance` skill, Quality Kit requirements (current audit worktree contains V4; user-provided newer instructions govern), and official Android `jetpack-compose-performance` and `android-profiler` skills from `android/skills` checkout. Relevant official workflows/references: Compose performance, Perfetto trace recording/system trace analysis.
* Queried GitHub metadata (branch, license, stars, pushed date, latest release when present), open issues and PR list; details captured in manifest and roadmap.

## Historical baseline: former PR #99 head

At commit `2a30630e8bc30f1449a7dfbcd1845c9139fd9738` in an isolated worktree, ran `:app:testDebugUnitTest :app:assembleBenchmark --no-configuration-cache`; Gradle reported `BUILD SUCCESSFUL in 5m 26s` (84 tasks). Parsed test XML: 181 tests, 0 failures, 0 errors, 0 skipped across 38 suites. `downloadBundledYtDlp` verified version `2026.08.19`, SHA-256 `1FA6733C37EA6FB51C99AD8FE785E7B7E5F3246C9B980230329D4FB72ED8D4D6`.

* Variant: universal `benchmark` APK, package `com.gxbriel.soundo.benchmark`, versionCode 2 / versionName 1.1; size 168,677,904 bytes; SHA-256 `B68C805BBEB2303E80B6DA9E78545CDFFB8C5751963CC22D8C193B0023037983`.
* Device: TrebleDroid with GApps, LineageOS 14 GSI, API 34. Selected the sole `adb devices -l` entry with status `device`; serial intentionally omitted from this report.
* Scenario: installed/updated only isolated `.benchmark` package, launched its launcher activity using `monkey`, confirmed visible `MainActivity` and process startup. A short logcat sample contained no `FATAL EXCEPTION`.
* Result boundary: this is an installation/startup smoke check only. No UI journey, audio playback, download, provider/network fixture, Macrobenchmark, Perfetto, frame timing, CPU/PSS/GC, waveform latency or before/after comparison was executed. This GSI smoke is not evidence of performance on a retail device. No production package/data was modified. Benchmark package was left installed and force-stopped after the smoke check; it was not uninstalled.
* Build warnings: `llvm-strip` could not strip bundled `libffmpeg.zip.so` and `libpython.zip.so` because the payloads are ZIP archives with `.so` names; AGP continued and retained them. Also emitted Kotlin deprecation, Rutube always-true condition, and C++ warnings; build succeeded.

## Consolidated provider candidate — PR #109

At code head `3b664f5bb619a5164b943a6a5a393030e454315c`, integrated changes from former PRs #99/#100, and ran:

* `:app:testDebugUnitTest :app:assembleBenchmark --no-configuration-cache` — `BUILD SUCCESSFUL in 4m 3s` (84 tasks); XML reports: 189 tests, 0 failures, 0 errors, 0 skipped. Gradle verified yt-dlp `2026.08.19`, SHA-256 `1FA6733C37EA6FB51C99AD8FE785E7B7E5F3246C9B980230329D4FB72ED8D4D6`.
* `:benchmark:connectedBenchmarkBenchmarkAndroidTest` filtered to `com.gxbriel.soundo.benchmark.AudioCodecInspectorDecodeTest`, with exact serial supplied through `ANDROID_SERIAL` and `android.injected.device.serial` — `BUILD SUCCESSFUL`, 1 test passed. The test uses a generated 10-second MP3 and a half-truncated copy that retains a 10-second Xing header; decoded duration of the truncated copy was rejected.
* Device: TrebleDroid with GApps, LineageOS 14 GSI, API 34. Only `com.gxbriel.soundo.benchmark` and its test package were installed/updated. App was force-stopped afterwards; no production package/data was modified. Serial omitted.
* App artifact: universal `benchmark` APK, `com.gxbriel.soundo.benchmark`, 168,679,348 bytes, SHA-256 `C9E238FB0141F22A64C9F49143E124EB999C556BF3C425278C565A9F032B5718`. This remains a benchmark artifact, not release/AAB delivery size.
* Limitation: this verifies only synthetic decoder completeness plus app startup, not live SoundCloud/Hitmo/RuTube provider downloads, audio playback, transfer speed or performance. #98 remains open for owner-approved full-track fixtures.

## Not executed / no result claimed

No live provider/network fixture, full playback or download E2E, visual QA, Macrobenchmark, Microbenchmark, Perfetto trace, PSS/CPU/GC/energy/audio underrun or waveform latency measurement. Therefore no performance comparison or before/after improvement is claimed. No APK size conclusion applies to production release/AAB delivery.

The audit checkout's Quality Kit is V4 while the current user-supplied policy says V5. The separate PR #102 is the pending V5 migration; do not copy it into this audit branch or claim the V5 config was run. Official skills checkout references must be pinned in manifest as local clone SHAs; further specialized `r8-analyzer`, `anr-audit-and-fix`, and `testing-setup` skill workflows were not read/applied here, so those checks are NOT INVESTIGATED.

## Measurement plan

Use only authorized test device after `adb devices -l`, select exact serial, isolated `.benchmark` package, synthetic/local licensed fixtures and no production data. Record model/API/variant/APK SHA/scenario; use at least 10 cold starts plus warm repeated navigation; compare identical builds. Collect TTID/TTFD, FrameTimeline P50/P95/P99, Jank, CPU, PSS, allocations/GC, waveform cold/warm latency, library/search latency and APK bytes. For download throughput, use explicitly authorized small fixtures and separate resolver, transfer, decode and MediaStore commit time. Do not equate emulator/idle FPS with physical-device scrolling performance.
