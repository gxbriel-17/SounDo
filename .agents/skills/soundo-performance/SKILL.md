---
name: soundo-performance
description: Required SounDo workflow for Android/Compose performance, startup and prewarming, Aurora/AGSL, graphics layers, navigation, scroll, frame drops, profiling, memory, R8, baseline profiles, and UI/playback regressions.
---

# SounDo performance workflow

## 0. Load the real skills first
Follow root AGENTS.md and GXBRIEL-Android-Quality-Kit-v5.0/AGENTS.md. Read docs/performance/README.md (including the upstream version pin), the engineering playbook, the assigned issue and existing PRs. Fetch and record the actual base and branch SHA. All workstreams (#63 graphics, #54 startup, #48 parent, waveform included) belong to gxbriel-17; his agents may execute and visually validate any of them. Do not duplicate existing implementations.

For Compose/UI/graphics work, open the installed official **jetpack-compose-performance** SKILL.md and its relevant references before proposing or editing fixes. Audit all seven categories in the affected scope. For traces, jank, startup, CPU/GPU/memory use **android-profiler**, read its environment setup and matching workflow before running commands. Use **r8-analyzer**, **anr-audit-and-fix**, **testing-setup** when relevant, not indiscriminately. Existing plugin or complete upstream skill installation takes precedence over downloading duplicates. Verify actual paths and versions on each host. If discovery fails, read the full upstream skill directory at the documented pin, including references and license; do not pretend a link or this wrapper is the official skill. Do not silently change the pin or copy incomplete upstream files. If installing a newer version is necessary, record source/version and coordinate the update. Never install all skills blindly.

Official catalog: https://developer.android.com/tools/agents/android-skills
Official repository: https://github.com/android/skills
Compose skill: https://developer.android.com/agents/skills/jetpack-compose/jetpack-compose-performance/skill
Profiler: https://github.com/android/skills/tree/main/profilers/android-profiler
Android CLI: https://developer.android.com/tools/agents/android-cli/commands/skills_add
If authorized by the user and no installed equivalent is available, Android CLI supports `android skills add --agent=codex jetpack-compose-performance` and `android skills add --agent=codex android-profiler` (installs/updates current upstream; check provenance policy first). Check actual discovery after installation; for other agents use their supported configuration. If no access, report it and proceed only with safe source inspection. For SounDo device QA, follow root AGENTS.md §6.2; select an exact connected serial and preserve production data.

## 1. Diagnose before changing
- Read https://developer.android.com/codelabs/jetpack-compose-performance for measurement methodology, https://developer.android.com/develop/ui/compose/graphics/draw/modifiers for layer/compositing choices, https://developer.android.com/topic/performance/appstartup/analysis-optimization for startup work and https://perfetto.dev/docs/data-sources/frametimeline for frame diagnosis. Use sections relevant to the hypothesis and record references used.
- Compare actual master/current patch and prior evidence. Separate instrumentation overhead, cold/warm paths, CPU work, RenderThread/GPU and SurfaceFlinger deadlines. Frame CPU time is not displayed FPS; Buffer Stuffing alone does not establish a shader bottleneck. Use marker-bounded FrameTimeline and inspect GC, allocations, main thread stalls, scheduling and GPU completion where available.
- Inspect hidden tab draw/layout/state collectors, full-screen crossfade/offscreen alpha layers, library refresh/sort after navigation, banner/WebView lifecycle, image cache, progress propagation and allocations. Respect current behavior and avoid blanket stability annotations or speculative rewrites.

## 2. Run focused experiments (not assumed fixes)
- Startup (#54): bounded cancellable preparation of critical cached state, visible images/fonts/icons and reusable shaders. Compare first real draw and first interaction. No artificial splash duration, no network/ads/full library scan gate, no main-thread blocking, no eager construction of every screen. Test GPU upload/prewarm only if evidence shows first-use cost; do not claim dynamic frames can all be precompiled.
- Aurora (#63): compare existing implementation with actual smaller render targets (50%, 25%, 12.5% per dimension where feasible), reusable precomputed soft textures with layer transforms, and holding the last frame during transitions. Confirm actual buffer size, visual fidelity, GPU cost, memory and API fallback; changing coordinate uniforms alone is not reduced resolution. Validate motion/appearance against the design criteria; owner or delegated agent may perform visual acceptance under root AGENTS.md §3.1. Stop hidden/background decorative work, not audio.
- Navigation: defer rapidly changing reads to appropriate phase, reduce competing work and redundant full-screen passes, keep state without keeping expensive invisible rendering or collectors alive. Test rapid toggles, cancellation, accessibility and back behavior. Do not defer required state persistence, audio, downloads or payment/ads obligations. A coordinator is optional only if it simplifies lifecycle and measurements justify it.
- Reuse existing implementations and test infrastructure. Use one causal change at a time; stop repeating expensive R8/device runs without a new hypothesis or invalidated measurement. Fast compile/unit checks may screen changes; final comparisons require equivalent release-like minified profileable variants.

## 3. Evidence and release gate
Follow docs/performance/README.md and the single Quality Kit config. Routine non-destructive QA on owner-provided ADB-authorized phones and emulators needs no per-run or SHA-bound approval. Select an exact serial, use an isolated benchmark package, and never clear/uninstall production or access private audio. No raw device identifiers/logs in GitHub. No connected tasks via Kit runner.
- Compare same base, dataset, refresh rate, variant, compilation/profile mode, environment and scenario; alternate A/B order, repeat and report failed/excluded runs and why. Use marker-bounded first and repeat Home/Library transitions plus a small populated fixture (large stress datasets deferred after 1.2 per root §§0/6.4), scroll with playback, player morph and startup. Coordinate waveform with owner.
- Report TTID/TTFD, frameOverrun P50/P95/P99, deadline misses/jank, CPU frame time separately, memory/GC and visual/audio regressions. Targets: P95 overrun <= 0 ms and jank <5% at 60 Hz where feasible; these are investigation targets, not already accepted release budgets. Document 90/120 Hz separately. Do not establish release budgets from a single GSI or incomplete run. Preserve raw local traces and sanitized evidence.
- PR/issue report must name skills actually read (path/version and relevant references), causal hypothesis, exact files/symbols, baseline and after SHAs, tests/metrics and limitations, visual sign-off if needed. If missing tool/device/reference, say so; never mark unrun tests as passed. Link existing issue; no auto-close of parent gates.

Direct execution: benchmark isolation is for measurements, not routine implementation or functional UI tests. Reuse current checkout and normal debug/QA build. No extra worktrees, test projects or stress suites unless a concrete problem needs them. Root §0 supersedes older isolation and scope requirements.

## Android Performance Analyzer

For trace recording and analysis, follow [APA and Perfetto](../../../docs/performance/android-performance-analyzer.md). Use the installed profiling skills on demand and retain raw traces locally.
