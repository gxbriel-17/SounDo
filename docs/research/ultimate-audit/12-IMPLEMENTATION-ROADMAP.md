# Implementation roadmap and GitHub triage

Owners follow repository `AGENTS.md`: technical workstreams to gxbriel-17; visual/waveform end-to-end to armora-alebarda. This report does not reassign existing issues.

## P0 — current release blockers

1. **Download integrity / recovery** — #99/#100 are closed as superseded, not merged; selected fixes and compatible regression coverage are candidates in [#109](https://github.com/gxbriel-17/SounDo/pull/109), which must pass on the updated master before adoption is complete. #110's bounded prefetch wait/session-generation handling is already merged. #98 stays open. The #109 branch retains decoded-to-EOS completeness, cancellation, sanitized diagnostics, non-destructive storage, and safe preview/short-track regressions. The old head passed 189 unit tests, benchmark build and a synthetic MP3 decode instrumentation test on API 34. Following merge with current master, local `:app:compileDebugKotlin` and `:app:testDebugUnitTest` pass (199 tests, 0 failures/errors/skips), as does `:app:assembleBenchmark --no-configuration-cache`; updated PR CI is still pending. Full authorized provider E2E remains unproven until fixture URLs are supplied.
2. **Playlist session reliability** — #67: task-owned state, cancellation semantics, bounded prefetch and deterministic 1/10/50/500 task simulations. Do not invent route fallback or increase network rate without evidence.
3. **Waveform release behavior** — #94/#103 owned by Anya; await the actual renderer/decoder A/B and visual review. No competing implementation.

## P1 — measurable reliability and performance

4. #48/#63/#54 startup + tab/scroll benchmark on owner test phone; set budgets after baseline and trace review. Isolated `.benchmark` variant already exists.
5. #83 playback matrix: service recreation, queue restore, audio focus/noisy, seek and gapless transitions on local synthetic/licensed fixture. Source review found the 250ms active ticker still invokes broad `updateState()` although `Player.Listener.onEvents` already publishes event-driven state; experiment with a progress-only tick while preserving 5s cursor persistence and command/event updates. Read the official Android Skills checkout pinned at `34c494c3338b336e14c8b7af7f64da7c119a7884`: Compose performance skill and state/effects references, plus Android Profiler skill, environment setup and Perfetto analysis workflow. No trace was supplied/captured and no profiling command or performance change is claimed.
6. #58 library scale/MediaStore recovery tests with fake/test data; do not touch user library. Read-only `EXPLAIN QUERY PLAN` using exported Room v6 schema + SQLite 3.49.1 shows tracks/history/playlists and active sessions scan plus temp sort; playlist link queries use primary-key prefix but sort by position. Candidate ordering indexes remove temporary sort for common lists, but adoption needs seeded realistic cardinalities, query/runtime benchmarks, a safe additive migration, and coordination with the active #58 branch. No schema or user data changed.
7. New narrow technical issue candidate: secure/reproducible yt-dlp asset provenance in `app/build.gradle.kts` (pin release + SHA256, fail-closed and atomic write; avoid `latest`). Check existing #98 scope before issue creation. No issue was created in this audit.

## P2 — measured enhancements

8. #7/#92: visual alternatives and screen-level QA by Anya. Asked Anya on #7 for target areas, current UI feedback and fresh references before preparing a gallery/mockup; visual changes remain pending her direction.
9. Coil 3.7.0 upgrade experiment and Media3 stable upgrade separately; compare API/behavior, resolved dependency graph, APK and same device scenarios.
10. Repository decomposition only when a specific seam has regression tests and reduces coupling in that flow.

## Open GitHub snapshot (2026-12-10)

Open draft PRs observed include [#110](https://github.com/gxbriel-17/SounDo/pull/110) playlist bounded prefetch/progress, [#109](https://github.com/gxbriel-17/SounDo/pull/109) provider integrity consolidation, [#103](https://github.com/gxbriel-17/SounDo/pull/103) waveform latency, [#102](https://github.com/gxbriel-17/SounDo/pull/102) Quality Kit V5 migration, [#93](https://github.com/gxbriel-17/SounDo/pull/93) library header, and [#89](https://github.com/gxbriel-17/SounDo/pull/89) tab transition. #99/#100 are closed as superseded by #109. Active open issues include #104 permission center, #98 download integrity, #94 waveform, #92 library UI, #83 player audit, #67 playlist reliability, #63 graphics, #58 local library, #54 startup, #48 performance, #21–#23 waveform. Asked Anya for visual direction on #7 and an update on FFmpeg coverage in #94; both replies pending at report update.

## Acceptance discipline

Each technical PR: cite upstream exact SHA/path and license; test targeted failure modes; report variant/device/APK SHA; do not claim performance without before/after. Each UI/waveform PR: Anya's actual confirmation and screenshot required. Never direct-push master, auto-close parent issues, or merge an existing PR based only on audit text.
