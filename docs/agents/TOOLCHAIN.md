# SounDo agent toolchain — 2026-12-11

## Goal
Use the strongest relevant capabilities, not the largest number of installed plugins. Repo configuration is shared on both PCs; global MCP credentials, installed programs, runtime skill discovery and device availability are machine-specific and must be verified locally. Presence of files is not evidence that a tool executed.

## First-run inventory (Windows, repository root)
Run `powershell -NoProfile -File tools/agent-toolchain/doctor.ps1`. Then in the actual agent client inspect MCP servers and skill discovery; for Codex use `codex mcp list` locally and available skill UI. Do not paste raw configuration/output if it includes credentials, personal paths or serials. Check `android skills list --agent codex` if Android CLI supports that agent name (inspect --help on installed version), and `android skills find --help` / `android skills add --help` before installing. Confirm an actual read-only call to required MCP, a public docs query, and tool availability. Inventory is read-only and never installs software or contacts a device. For Android work separately run adb devices -l locally under §6.2.

## Official Android skills — verified source catalog
Pinned upstream reference: https://github.com/android/skills/tree/3b5552aefa4cdf0fe5996a002ff4dea7f0e14fe9
Names below verified from upstream SKILL.md front matter. Install selected relevant skills using official Android CLI (e.g. `android skills add jetpack-compose-performance` after inspecting help and choosing the correct client/project); alternatively read pinned full skill + references. Record actual installed source/version/commit, review changes before updating. Do not blindly install all skills or migrate dependency versions.

| Scope | Required relevant skills | Evidence |
| --- | --- | --- |
| Android tooling | android-cli (devtools/android-cli) | actual docs query / selected tool |
| Compose UI, theme, layout | jetpack-compose-performance, adaptive, edge-to-edge as applicable | actual rendered screenshots, size/theme cases |
| Startup/jank/memory/ANR | android-profiler, anr-audit-and-fix as applicable; soundo-performance | Perfetto, Macrobenchmark, baseline vs candidate |
| Tests | testing-setup; soundo-agent-workflow | scoped unit/instrumentation/screenshot results |
| Permissions, intents, JNI | android-permissions-security, android-intent-security, android-jni-security as relevant | denial/revoke/share/native tests; no private data |
| Release/shrinking | r8-analyzer; agp-9-upgrade only for an explicitly scoped migration | R8/lint/build and ABI/16KB checks |
| Player, downloads, Room | android-cli, testing-setup, android-profiler as relevant; official exact-version Media3/Room docs and source | queue/seek/storage/decoder tests |

Media3 Cast skill is for Cast integration, not general playback; do not install or add Cast unless scoped. No Play Billing migration for YooKassa, no unrelated AI/camera/Wear/XR skills.

## MCP / tool routing
- GitHub: existing authorized connector or official GitHub MCP (read-only by default for discovery/review) or gh; verify repository identity, actual CI and merge status. https://github.com/github/github-mcp-server. Avoid giving tokens broader scopes than needed. One authorized writer integrates.
- Android documentation: official Android CLI docs search, developer.android.com (Markdown where supported) or pinned upstream source. https://developer.android.com/tools/agents/android-cli
- Context7: optional version-specific public library docs. Official https://github.com/upstash/context7; use only public API/library queries, not private source or secrets.
- OpenAI Docs MCP: optional for Codex configuration and skills, not Android API truth. https://learn.chatgpt.com/learn/docs-mcp
- Native device: Android CLI / ADB / Android Studio; exact authorized serial and isolated benchmark package. No need for third-party Android MCP if official tools work. Inspect actual screen, interaction, logcat filtered to app and benchmark traces.
- Figma MCP only if actual owner-approved Figma file is the source. Browser/Playwright only for web mockups or approved payment/backend web flows, never substitute for Compose QA. Linear optional only if the owner chooses it as a connected tracker; GitHub remains canonical.
- No unrestricted filesystem, terminal, database, secret-manager or payment MCP by default. Local shell/Git/Gradle are sufficient. No auto-installing unknown MCP servers, no auto OAuth, no permission widening. Review official package provenance and pin installed executable versions.

Optional Codex remote docs configuration: see mcp.example.toml. Review and copy selected blocks into trusted project or personal config only after owner approves connections. No secrets in repo. `codex mcp list` confirms registration, not successful tool calls. Other agents use their own documented config.

## Native UI feedback loop (important for #22, #23, #63, #92)
Current official Android CLI supports headless Compose rendering: inspect `android preview list --help` and `android preview render --help`, select the actual module/variant and discovered FQN, then render with e.g. `android preview render :app --fqn=<actual-preview-fqn>`. Read the PNG and component tree when available; compare actual before/after, themes and sizes. This can operate without a running device or IDE in supported CLI versions. It does not replace interaction, scrolling, actual playback, GPU/jank or release validation. For an open compatible Android Studio instance, use `android studio --help` for semantic analysis/declarations/usages and preview rendering when supported. If CLI/IDE lacks these capabilities, use existing Compose Preview or isolated ADB device tests, not fabricated screenshots. See https://developer.android.com/tools/agents/android-cli/commands/preview_render and https://developer.android.com/tools/agents/android-cli/commands/studio.

## Setup on each PC (explicit installation only)
Official Android CLI download: https://developer.android.com/tools/agents/android-cli/download . Verify current installed CLI and its help; older SDK commands named android are not equivalent. After owner authorizes installing/updating the selected official skills, example PowerShell in a local Codex environment:

```powershell
$skills = @(
  'android-cli','jetpack-compose-performance','adaptive','edge-to-edge',
  'android-profiler','anr-audit-and-fix','r8-analyzer','testing-setup',
  'android-permissions-security','android-intent-security','android-jni-security'
)
foreach ($skill in $skills) {
    android skills add --agent=codex $skill
    if ($LASTEXITCODE -ne 0) { throw "Failed to install $skill" }
}
android skills list --agent=codex
codex mcp list
```

This installs/updates the official current versions in Codex's supported skill locations, not necessarily the pinned reference revision. Do not overwrite locally customized skills without review. For other clients choose the actual supported agent name; do not install unused integrations. Restart/open a new trusted session and verify skill discovery and real tool calls. No auto OAuth, no secrets. See https://developer.android.com/tools/agents/android-cli/commands/skills_add.

## Orchestration
Project Codex roles in .codex/agents; current supported clients discover them in trusted project. Parent model/permissions inherited; roles do not enforce a separate sandbox. Parent handles changes, PR and merge. Use at most three concurrent child roles, usually one researcher + one reviewer or QA, with one writer per scope and a single device coordinator. Simple tasks execute directly. Use independent review for P0/security/storage/concurrency/payment; if runtime lacks subagents, sequential equivalent. Never duplicate another agent's active issue.

## PR evidence (copy)
- Scope/issue and checked base/head:
- Skills actually read (source + version):
- Tools actually invoked (sanitized summary, result):
- Reproduction / tests / screenshots / traces:
- Independent review and disposition:
- Missing tools/checks and fallback or exact blocker:
- Merge/issue acceptance per AGENTS.md §4.1/4.2:

## References
https://learn.chatgpt.com/docs/agent-configuration/subagents
https://learn.chatgpt.com/docs/extend/mcp
https://developer.android.com/tools/agents/android-skills/browse
https://developer.android.com/tools/agents/android-cli/commands

## Release-first workflow
See [RELEASE_FIRST.md](RELEASE_FIRST.md). Large library stress fixtures are post-1.2; ordinary real checks remain. Use the existing Quality Kit for visual and performance comparisons. Local hooks may require trust and may not run in cloud orchestration; they are advisory, not a security or release gate. Never report automatic review as enabled until a real review arrives.
