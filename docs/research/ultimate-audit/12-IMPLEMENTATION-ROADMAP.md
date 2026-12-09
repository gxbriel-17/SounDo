# Implementation roadmap and GitHub triage

Owners follow repository `AGENTS.md`: technical workstreams to gxbriel-17; visual/waveform end-to-end to armora-alebarda. This report does not reassign existing issues.

## P0 — current release blockers

1. **Download integrity / recovery** — reconcile #99 (`dba14d0`) and #100 (`0da8115`) under #98. They remain separate open drafts; #99 has integrity/provenance changes while #100 overlaps on 14 files. The `DownloadRepository.kt` patch in #100 also reverses sanitized logging, so do not cherry-pick the commit wholesale. Preserve its useful provider-duration correction and unique Hitmo/provider regression tests selectively. #99 now serializes the process-local quick FIFO and propagates cancellation while recovering the worker; `:app:testDebugUnitTest` passed (184 tests, 0 failures/errors/skips). Acceptance still requires authorized provider fixtures, decoded full-track duration, correct routing, no preview promotion/false success, cancellation/recovery and MediaStore correctness. Full provider E2E is still unproven.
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

Open draft PRs observed: [#103](https://github.com/gxbriel-17/SounDo/pull/103) waveform latency, [#102](https://github.com/gxbriel-17/SounDo/pull/102) Quality Kit V5 migration, [#100](https://github.com/gxbriel-17/SounDo/pull/100) download recovery, [#99](https://github.com/gxbriel-17/SounDo/pull/99) provider integrity, [#93](https://github.com/gxbriel-17/SounDo/pull/93) library header, [#89](https://github.com/gxbriel-17/SounDo/pull/89) tab transition. All target master. `#99/#100` are overlapping P0, requiring maintainer-led diff consolidation. Active open issues include #104 permission center, #98 download integrity, #94 waveform, #92 library UI, #83 player audit, #67 playlist reliability, #63 graphics, #58 local library, #54 startup, #48 performance, #21–#23 waveform. The audit added no public comments or issue mutations.

## Acceptance discipline

Each technical PR: cite upstream exact SHA/path and license; test targeted failure modes; report variant/device/APK SHA; do not claim performance without before/after. Each UI/waveform PR: Anya's actual confirmation and screenshot required. Never direct-push master, auto-close parent issues, or merge an existing PR based only on audit text.
