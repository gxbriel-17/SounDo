# Execution workflow V5
This generic workflow never overrides a target project's device rules. For SounDo, root AGENTS.md §6.2 permits routine non-destructive tests on owner-provided ADB-authorized phones and emulators without per-run or APK-hash approval; select the exact serial and use an isolated benchmark package.
1. Discover project Gradle modules/tasks, actual applicationId, test variants and current git SHA. Do not assume kit defaults match.
2. Discover skills in project .agents/skills and agent installed skill catalog. Read actual SKILL.md and relevant references before edits. Missing skill: use official docs below, record fallback, continue. Never claim a skill was used merely by naming it.
3. Route by scope: Compose/jank → jetpack-compose-performance + android-profiler; startup → Macrobenchmark/Baseline Profiles; network/download → HTTP fixtures, cancellation, retry, integrity; audio → Media3 lifecycle, underruns, queue, offline; games → frame pacing, allocations, thermal, save integrity; security → manifest, secrets, dependency review. Use existing tests first.
4. For SounDo, follow root AGENTS.md §6.2: routine non-destructive QA may use an owner-provided ADB-authorized phone or emulator without per-run or APK-hash approval. Run `adb devices -l`, select an exact serial with status `device`, and use `adb -s SERIAL`. Physical devices are valid; prefer them for performance. Gradle connected tasks may target multiple devices: verify task/device selection and use the isolated package. Preserve production app data; never access personal files or clear/uninstall production.
5. Baseline → one focused change → repeat same scenario, device, refresh rate, variant, compilation, fixture and thermal conditions. Use release-like non-debuggable profileable build for performance; debug for functional QA. Measure startup TTID/TTFD, frame overrun p50/p95/p99, memory, CPU, audio underruns as relevant. Do not invent universal thresholds. Use actual traces to identify bottleneck.
6. Soundo smoke: search each provider, authorized complete download, decoded duration, cancel/retry, offline playback, seek, queue, background/foreground, waveform first/warm cache, Free/PRO ad gate with test entitlement only. No live payment. Check old/new behavior and regression fixtures.
7. Report commit, commands, actual outcomes, device model/API (not serial in public report), APK SHA, baseline/after and blockers. Separate FAIL, NOT MEASURED, PASS. Missing optional tooling never blocks unrelated work.

Official references:
- https://developer.android.com/tools/adb
- https://developer.android.com/topic/performance/measuring-performance
- https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview
- https://developer.android.com/topic/performance/baselineprofiles/overview
- https://developer.android.com/develop/ui/compose/performance
- https://developer.android.com/media/media3
- https://perfetto.dev/docs/
