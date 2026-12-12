# Mandatory local agent bootstrap — SounDo, 11 December 2026

Owner explicitly authorizes routine installation of this curated free official developer toolset on both development PCs. This is a one-time missing-capability setup, not a feature, release gate, blanket credential grant, or instruction to bypass trust/approval. Use the actual client (Codex desktop/CLI/IDE, or supported equivalent). Do not ask the owner to do steps the agent can execute; owner action is reserved for interactive login, trust, licensing/cost or permission boundaries. Do not perform destructive actions or publish/deploy/pay.

## 1. Inspect and install missing capabilities
From repo root in trusted local Codex:
```powershell
powershell -NoProfile -File tools/agent-toolchain/bootstrap.ps1
android skills list --agent=codex
codex mcp list
```
Inspect the plugin UI and actual skill list. If CLI/plugin is absent, use official installation instructions https://developer.android.com/tools/agents/android-cli/download and https://developer.android.com/tools/agents/android-cli/agent-plugins ; older SDK android command is not Android CLI. For a missing official Codex Android plugin, run:
```powershell
codex plugin marketplace add android/android-cli-plugin
codex plugin add android-cli@android-cli-plugin
```
Alternatively use `bootstrap.ps1 -InstallAndroidPlugin` once if not installed. If marketplace already exists, skip marketplace add and install the plugin through its supported UI/CLI. Inspect help if client differs. Do not install a duplicate Android CLI or upgrade working SDK/AGP versions.

All 11 approved official Android Skills in tools/agent-toolchain/toolchain.json must be installed when the local client supports them, but loaded on demand. Check existing actual skill discovery first; install only absent skills. Example (replace with actual missing names):
```powershell
./tools/agent-toolchain/bootstrap.ps1 -InstallSkills android-cli,testing-setup
```
For other agents use Android CLI supported agent name and official skills add syntax. If skill exists but provenance is unclear, inspect before changing; never overwrite customized skills silently. Use pinned upstream full SKILL.md and references as fallback. Reference pin is an audited catalog, not a claim that the current installed version matches.

## 2. MCP / plugins — capability tiers
| Capability | Approved tool | Required use |
|---|---|---|
| Android native development | Official Android CLI plugin + Android Studio integration | Native UI, ADB, previews, docs, symbols/usages, dependency facts, journeys, debugging as supported |
| Android best practices | 11 official Android skills | Load matching full skill/reference before implementation |
| GitHub | Existing authorized GitHub MCP/connector or gh | Issue/PR/CI/actual source/merge; read-only MCP for investigation, authorized single writer for integration |
| Library/API documentation | Context7 MCP/plugin | Public exact-version library docs; validate against official source |
| Codex/agent tooling | OpenAI Developer Docs MCP | MCP/config/skills/hooks/code review questions |
| Cloudflare Workers | Cloudflare Docs MCP | #42 backend public API and security docs; no production API credentials |
| UI native smoke | Android Journeys / existing ADB, Compose tests | Small actual interaction scenarios; do not introduce a new UI harness just for tooling |
| Profiling | Android CLI profiler/LeakCanary (if available without production dependency change), Perfetto, Macrobenchmark, Quality Kit V5 | Use for actual suspected leak/jank, not every PR |
| Web UI/backend | Existing browser tool or Microsoft Playwright MCP | Only web mockup/test payment flow, never a substitute for native Android QA |
| Design source | Figma MCP if approved design file exists | Read-only design reference when relevant; do not force a Figma migration |
| Mobile E2E alternative | Maestro MCP if already available/needed | Optional only if official Android Journeys/ADB/tests cannot cover the scoped case |
| Release/security | Existing Gradle, lint, R8, apksigner, zipalign, dependency review, migration tests | Real release gate #12; avoid unrelated scanner installations |

Public OpenAI and Cloudflare documentation MCP endpoints are configured in trusted project .codex/config.toml. Verify real calls. Context7: if absent, install official plugin:
```powershell
codex plugin marketplace add upstash/context7
codex plugin add context7@context7-marketplace
```
or use `bootstrap.ps1 -InstallContext7Plugin` once. OAuth may need owner interaction. If missing/auth unavailable, use Android CLI docs and exact upstream sources; do not block release. For GitHub MCP, official read-only endpoint https://api.githubcopilot.com/mcp/readonly is optional if equivalent connector already works. Set credentials in supported client settings, not repository files. No tokens on command line, no permission widening. Public documentation queries contain only public API/library details, not private SounDo source, paths or logs. Cloudflare account API, YooKassa live payment API, production DB and paid device streaming are not auto-authorized. Optional tools are installed only when a real task requires them, via verified official distribution, no random servers or unnecessary npm latest executions.

## 3. Prove actual activation, not just installation
After installation open a fresh trusted session if necessary. Verify:
- Android CLI help identifies skills/docs/preview/journeys; query official docs using `android docs search --help` and an actual public query for the task. Confirm relevant skill appears in active client and read its actual SKILL.md and references.
- Actual GitHub read call for current SounDo master and issue/PR; Context7 resolve/query public Android library or Kotlin docs; public OpenAI/Cloudflare doc search when applicable. Never copy raw credential output.
- For UI task, render an actual Compose preview or inspect isolated app screenshot; for device interaction use §6.2 exact serial. For performance run a short relevant existing scenario. No large library datasets for 1.2.
- For risky tasks use independent subagent/reviewer; record concrete result. If local hooks run, `python tools/agent-toolchain/hooks.py --summary` is supplementary evidence, not proof of tests.

Report each relevant capability: VERIFIED (actual call), INSTALLED_NOT_VERIFIED, UNAVAILABLE (exact reason), or NOT_NEEDED (scope). Record source/version where possible. Do not turn bootstrap into an endless project: reuse working setup, don't reinstall every session, don't stop with an inventory report; continue the assigned release blocker. If local tools unavailable in cloud or in this session, report exact limitation and use equivalent. No additional issue merely for setup.

## Official sources
- Android plugin: https://developer.android.com/tools/agents/android-cli/agent-plugins
- Android Skills: https://developer.android.com/tools/agents/android-skills ; https://github.com/android/skills
- Android CLI: https://developer.android.com/tools/agents/android-cli
- Codex MCP: https://learn.chatgpt.com/docs/extend/mcp
- Context7: https://context7.com/docs/installation
- GitHub MCP: https://github.com/github/github-mcp-server
- Cloudflare docs MCP: https://developers.cloudflare.com/agents/model-context-protocol/cloudflare/servers-for-cloudflare/
- OpenAI Docs MCP: https://developers.openai.com/learn/docs-mcp
- Playwright MCP: https://github.com/microsoft/playwright-mcp
- Maestro MCP: https://docs.maestro.dev/get-started/maestro-mcp
