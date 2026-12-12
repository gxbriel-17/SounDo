# Release-first: SounDo 1.2

Owner priority 11 December 2026: publish a stable update in RuStore as soon as the real release gates are satisfied. Avoid scope creep. No mandatory 100/500/1000/5000-track fixture generation or long stress/energy matrix before 1.2. Existing small synthetic/licensed audio fixtures and normal scenarios suffice for the initial gate; preserve actual migration, authorized download, seek, storage, payment and release safety verification.

## Daily workflow (one owner per scope)
1. Select the most important unresolved release blocker from #12, #98, #23, #42, #104; finish existing PRs first. Do not start new optional features.
2. Reproduce the actual problem; use relevant official skills and MCP. A simple fix needs no subagent ceremony. For data loss/payment/security/concurrency use independent review. Parent integrates.
3. Run focused tests, existing Android CI, and only relevant visual/performance/device checks. Fix real regressions, report unverified scenarios. Use short normal playback/scroll scenarios, not large libraries. Do not require the entire release suite for an independent safe PR.
4. Merge verified scope, audit related Issues, close accepted tasks. Move on while CI is running, without duplicate PRs.
5. Owner decides publication; no actual payment or store upload without explicit approval.

## Automated review
Enable the official Codex GitHub Code Review integration in the owner's Codex repository settings if available: https://developers.openai.com/blog/custom-code-review-rules-for-codex . The repository rules apply to reviewers; actual activation requires an authorized account setting and first real review. Do not create a paid API workflow or new secret automatically. In the meantime use the existing soundo_reviewer role or an independent authorized reviewer.

Review rules: flag only actionable defects, especially lost music/playlist relations, unsafe permission/credential exposure, wrong seek/queue, payment entitlement validation, crashes/ANR and proven regressions. Do not block on optional optimizations, formatting preferences or future features.

## Visual and performance regression checks (existing Quality Kit V5)
Use Android CLI preview render or actual isolated-device screenshots, same viewport/theme/fixture. Read actual before/after PNGs; use existing `quality4.py screenshot --help` and `quality4.py performance --help` to compare screenshots and comparable Macrobenchmark metrics. Record exact SHA/device/scenario. Intentional design changes may produce differences; do not make a pixel threshold an automatic correctness decision. Do not create new baselines, plugin upgrades or stress suites merely to satisfy tooling. For #48/#63 preserve normal-scenario performance acceptance and visual parity, with actual evidence; no invented FPS. Keep sensitive screenshots/traces local and attach only sanitized evidence.

## Codex hooks and observability
Project .codex/hooks.json uses supported SessionStart/PostToolUse events in trusted local Codex sessions. Review and trust hooks through the client; do not bypass the trust prompt. Python must be available. Some cloud orchestration modes do not execute local hooks. On each PC run from repository root:
```powershell
python tools/agent-toolchain/hooks.py --self-test
python tools/agent-toolchain/hooks.py --summary
```
The hook records only fixed categories (session/edit/shell/mcp/subagent/other), capped at 256 KiB per Git worktree metadata log. No commands, output, raw MCP names, paths, prompts, device IDs or credentials are recorded. Counts are advisory and do not prove that a skill was applied or a test passed. Post-edit diff check is cheap and advisory; not every edit mechanism is hooked. No build per edit, no auto retry loop, no network/ADB/merge. Use the PR evidence template for actual test results. To stop logging disable the local hook after reviewing client settings. Log path: `git rev-parse --git-path soundo-agent-events.jsonl`; never commit it.

## Deferred until after release
Large library fixtures and stress tests, extensive optional screenshot matrices, extra automated review services, new DSP/features and broad toolchain migrations. Do not create issues now just for deferred items. Revisit only when 1.2 is released or evidence shows a real release blocker.

## Direct execution (12 December)
Follow root AGENTS.md §0. A direct owner prompt is sufficient; issue is tracking, not authorization. Existing checkout/branch and normal debug/QA build by default. Group related accepted fixes in one PR; benchmark isolation only for actual benchmark/data-safety needs. No optional setup blocker, no repeating full audit, no new worktrees or special APKs by default. Continue independent tasks when one action is truly blocked. Preserve signing, migration, data, payment and genuine release gates.
