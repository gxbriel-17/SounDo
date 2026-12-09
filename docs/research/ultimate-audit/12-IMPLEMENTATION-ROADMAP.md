# Implementation roadmap and GitHub triage

Owners follow repository `AGENTS.md`: technical workstreams to gxbriel-17; visual/waveform end-to-end to armora-alebarda. This report does not reassign existing issues.

## P0 — current release blockers

1. **Download integrity / recovery** — consolidated #99 (`2a30630`) and compatible #100 (`0da8115`) coverage in [#109](https://github.com/gxbriel-17/SounDo/pull/109), code head `3b664f5`. #99/#100 are closed as superseded; #98 stays open. The combined code retains decoded-to-EOS completeness, cancellation, sanitized diagnostics and non-destructive storage, and includes compatible preview/short-track regressions. `:app:testDebugUnitTest` passed (189 tests); benchmark build passed; one synthetic MP3 decode instrumentation test passed on API 34. Full authorized provider E2E remains unproven until fixture URLs are supplied.
2. **Playlist session reliability** — #67: task-owned state, cancellation semantics, bounded prefetch and deterministic 1/10/50/500 task simulations. Do not invent route fallback or increase network rate without evidence.
3. **Waveform release behavior** — #94/#103 owned by Anya; await the actual renderer/decoder A/B and visual review. No competing implementation.

## P1 — measurable reliability and performance

4. #48/#63/#54 startup + tab/scroll benchmark on owner test phone; set budgets after baseline and trace review. Isolated `.benchmark` variant already exists.
5. #83 playback matrix: service recreation, queue restore, audio focus/noisy, seek and gapless transitions on local synthetic/licensed fixture.
6. #58 library scale/MediaStore recovery tests with fake/test data; do not touch user library.
7. New narrow technical issue candidate: secure/reproducible yt-dlp asset provenance in `app/build.gradle.kts` (pin release + SHA256, fail-closed and atomic write; avoid `latest`). Check existing #98 scope before issue creation. No issue was created in this audit.

## P2 — measured enhancements

8. #7/#92: visual alternatives and screen-level QA by Anya. Audit supplied no current visual confirmation.
9. Coil 3.7.0 upgrade experiment and Media3 stable upgrade separately; compare API/behavior, resolved dependency graph, APK and same device scenarios.
10. Repository decomposition only when a specific seam has regression tests and reduces coupling in that flow.

## Open GitHub snapshot (2026-12-10)

Open draft PRs observed include [#109](https://github.com/gxbriel-17/SounDo/pull/109) provider integrity consolidation, [#103](https://github.com/gxbriel-17/SounDo/pull/103) waveform latency, [#102](https://github.com/gxbriel-17/SounDo/pull/102) Quality Kit V5 migration, [#93](https://github.com/gxbriel-17/SounDo/pull/93) library header, and [#89](https://github.com/gxbriel-17/SounDo/pull/89) tab transition. #99/#100 are closed as superseded by #109. Active open issues include #104 permission center, #98 download integrity, #94 waveform, #92 library UI, #83 player audit, #67 playlist reliability, #63 graphics, #58 local library, #54 startup, #48 performance, #21–#23 waveform. Phase 3 requested waveform review on #94; no response yet.

## Acceptance discipline

Each technical PR: cite upstream exact SHA/path and license; test targeted failure modes; report variant/device/APK SHA; do not claim performance without before/after. Each UI/waveform PR: Anya's actual confirmation and screenshot required. Never direct-push master, auto-close parent issues, or merge an existing PR based only on audit text.
