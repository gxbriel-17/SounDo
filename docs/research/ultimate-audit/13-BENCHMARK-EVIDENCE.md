# Benchmark evidence and executed checks

## Executed

* Root `origin` confirmed `https://github.com/gxbriel-17/SounDo.git`; default branch `master`.
* Audit checkout `research/ultimate-audit` at `c7d858cf90f1de8a60fc7e92668e72eebf863539`, equal to fetched `origin/master` at audit start; worktree clean before report changes.
* All 30 GitHub upstream repositories cloned locally (shallow); one extra Codeberg waveform clone. Commit/ref inventory was read. Existing incomplete directories were preserved, with separate `-audit` clones used where needed.
* Read source files from SounDo for Media3 service/controller, Room/MediaStore library, download repository and runtime, waveform loader/renderer, Gradle dependency and binary-fetch task. Read selected upstream Kotlin/C source listed in corresponding audit pages.
* Read SounDo `soundo-performance` skill, Quality Kit requirements (current audit worktree contains V4; user-provided newer instructions govern), and official Android `jetpack-compose-performance` and `android-profiler` skills from `android/skills` checkout. Relevant official workflows/references: Compose performance, Perfetto trace recording/system trace analysis.
* Queried GitHub metadata (branch, license, stars, pushed date, latest release when present), open issues and PR list; details captured in manifest and roadmap.

## Not executed / no result claimed

No Gradle build, unit or instrumentation tests, APK build/size analysis, R8 report, device selection or ADB commands, installation, playback/download, live network fixture, visual run, Macrobenchmark, Microbenchmark, Perfetto trace, PSS/CPU/GC/energy/audio underrun or waveform latency measurement. Therefore no measured comparison/before-after result exists. No current device model/API or APK SHA is applicable.

The audit checkout's Quality Kit is V4 while the current user-supplied policy says V5. The separate PR #102 is the pending V5 migration; do not copy it into this audit branch or claim the V5 config was run. Official skills checkout references must be pinned in manifest as local clone SHAs; further specialized `r8-analyzer`, `anr-audit-and-fix`, and `testing-setup` skill workflows were not read/applied here, so those checks are NOT INVESTIGATED.

## Measurement plan

Use only authorized test device after `adb devices -l`, select exact serial, isolated `.benchmark` package, synthetic/local licensed fixtures and no production data. Record model/API/variant/APK SHA/scenario; use at least 10 cold starts plus warm repeated navigation; compare identical builds. Collect TTID/TTFD, FrameTimeline P50/P95/P99, Jank, CPU, PSS, allocations/GC, waveform cold/warm latency, library/search latency and APK bytes. For download throughput, use explicitly authorized small fixtures and separate resolver, transfer, decode and MediaStore commit time. Do not equate emulator/idle FPS with physical-device scrolling performance.
