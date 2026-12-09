# Performance audit

## Evidence boundary

No device was profiled in this audit; no TTID/TTFD, frame-overrun, RAM, CPU, GC, energy or audio-underrun measurements are claimed. See [benchmark evidence](13-BENCHMARK-EVIDENCE.md). Used project `soundo-performance` skill and read the complete official Android `jetpack-compose-performance` and `android-profiler` skills from local `android/skills` checkout plus references listed in evidence. Existing issues #48, #54, #63 own most work.

## Static findings

* `:benchmark` is a separate `applicationIdSuffix = ".benchmark"`, profileable, release-derived build; Baseline Profile Gradle wiring and saved-in-source are present. This is a useful isolation pattern, **ALREADY IMPLEMENTED**. Audit generated profile content / coverage and actual install/run before claiming benefit.
* `PlaybackService` creates Media3 ExoPlayer and registers exact seek; `PlayerRepository` connects async and starts a ticker. Inspect ticker lifetime, listener invalidation, update cadence and queue restore in #83/#48; source existence alone does not quantify frame cost.
* `SoundoWaveform` draws paths in Canvas/draw modifier and clips played progress; `WaveformRepository` has bounded memory caches and a single local generation semaphore. **ALREADY IMPLEMENTED** high-level cache/Canvas pattern. Profile allocation and draw invalidation on a real player screen; no reason for speculative renderer rewrite (Anya owns waveform end-to-end).
* Image rendering uses Coil3 3.0.4. Upstream Coil 3.7.0 at manifest SHA has newer implementation, but compatibility and APK effect need dependency report and before/after benchmark; **EXPERIMENT**, separate dependency issue.
* [Android performance samples baseline profile generator](https://github.com/android/performance-samples/blob/c19237c/MacrobenchmarkSample/macrobenchmark/src/main/kotlin/com/example/macrobenchmark/baselineprofile/SampleBaselineProfileGenerator.kt) provides startup/user journey scenario structure; adapt scenarios to app-owned test fixtures, not its sample timings.

## Priority experiments

1. #48/#63: same physical device, same benchmark variant, 10 cold starts and repeatable tab-scroll/switch workload, report TTID/TTFD and FrameTimeline P50/P95/P99, plus PSS; preserve traces and exact APK SHA.
2. #54: startup checkpoints from `StartupTrace`; separately identify process, controller connect/restore, first Compose frame and content-ready. No fixed delay.
3. #83: seek/next/queue restore on local synthetic audio; verify audio underrun and state lifecycle under screen/Activity recreation.
4. Waveform: defer device experiment to Anya's #94 contract; compare source peaks/native decode/PCM, latency/cache hit and cancellation; no competing implementation.

No TOP-10 percentages: the existing metrics and current quality config have no numeric budgets in this audit checkout. Define gates only after baseline capture and owner agreement.
