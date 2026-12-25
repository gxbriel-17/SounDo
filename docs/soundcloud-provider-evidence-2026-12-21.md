# SoundCloud — evidence for public provider candidates (21.12.2026)

Refs #198, #199 and #188. This is a document-only supplement to #198, not proof of working live downloads and not approval to ship. No new infrastructure, paid services, secret in APK, or change to the existing download path.

## Ranked shortlist

| Candidate | Public documentation and budget | Capabilities evidenced by docs | Verdict |
| --- | --- | --- | --- |
| Prexzy | [Catalog](https://docs.prexzyapis.com/), [FAQ](https://prexzyapis.com/), [status](https://health.prexzyapis.com/). Advertises free, keyless, no rate limit in normal use; explicitly disallows abuse and bulk scraping. | Three SoundCloud search methods and two track download/resolver methods listed. Playlist and actual audio transport not demonstrated. All share one provider/failure domain. | RESEARCH_ONLY, priority 1. Confirm production traffic allowance and actual media host. |
| API SIPUTZX | [Home](https://app.siputzx.my.id/) declares free for personal, open-source and commercial usage, without keys; [terms](https://app.siputzx.my.id/terms) impose IP fair-use limits, prohibit selling access without permission, and give no SLA. [OpenAPI discovery](https://github.com/siputzx/mcp-apisiputzx), [status](https://status.siputzx.my.id/). | Track downloader identified in #198; OpenAPI fetch unavailable to current web tool, so exact schema not reverified here. Search/playlist/transfer not confirmed. | RESEARCH_ONLY, priority 2. Confirm allowed SounDo traffic, including ads/PRO, and actual audio host. |
| BTCH Downloader | [SDK](https://github.com/hostinger-bot/btch-downloader), [REST docs](https://backend1.tioo.eu.org/docs/api-reference). SDK documents a SoundCloud single-URL function returning JSON. SDK security policy names backend1.tioo.eu.org as backend. REST docs were not accessible to current web tool. | Track resolution documented; no proven playlist/search or transfer SLA. | RESEARCH_ONLY, priority 3. Verify current API schema, production permissions, limits, and independent upstream. |
| Samplecut | [API docs](https://samplecut.app/developers). No key, 3 calls/10 min and 20/day per IP; key plan 300 imports/month, key server-side only. | Individual track, hosted MP3/WAV, expiring link (~1h); no playlists or search. | REJECTED for unlimited production use; possible explicitly authorized small QA-only reference for transfer benchmarking. |
| RuangAPI | [SoundCloud](https://ruangapi.id/api/music/soundcloud), [pricing](https://ruangapi.id/pricing). Shared free quota 150 calls/month, API key required. | Search, track, playlist, download resolver. Actual media transport not confirmed. | REJECTED at zero budget for a public app. |
| Hep.gg Music | [Music docs](https://docs.hep.gg/docs/music/overview), [plans](https://docs.hep.gg/docs/plans). Free is dashboard use only, 100 songs/mo and no external API. API access/uncapped usage is on Full. | Library search by ISRC (not identical to SoundCloud search), unified SoundCloud downloader. | REJECTED: free external API is not available. |
| NextA / PuruBoy | [GitHub](https://github.com/RamzzzMD/APII) documents search and download; linked hosted homepage not accessible to web tool, production permissions/quotas unverified. README requires deployment for local use. | Claimed search and download; no independently verified hosted API. | RESEARCH_ONLY / low priority; no self-hosting. |

No verified free, production-authorized, truly unlimited **audio-transfer** provider yet. A provider returning a URL on the same SoundCloud CDN may not improve the observed ~60 KB/s path. Do not equate resolver speed with media throughput. An illustrative 300 active users × 10 downloads/day × 5 MB = 3,000 tracks/day and ~450 GB per 30 days; the actual SounDo usage is not measured by this estimate.

## Agent action / validation gates

- Coordinate #198 research and #199 provider engine; don't duplicate existing native resolver, HLS pipeline, or in-flight changes. Obtain explicit provider allowance for public Android usage at our expected volume; respect published fair use, per-IP/account limits and 429 Retry-After. Public keyless access is not a guarantee of unlimited load. Do not scrape web-only/undocumented interfaces, bypass controls or send user credentials.
- Confirm authorized download/content rights, provider terms and privacy/disclosure requirements. [SoundCloud API Terms](https://developers.soundcloud.com/docs/api/terms-of-use/) and [track download permissions](https://help.soundcloud.com/hc/en-us/articles/31423603670043-Manage-your-track-s-permissions-and-advanced-settings). Do not resolve private, preview-only, blocked or paid content outside permitted access.
- On a supplied, rights-cleared public test track, compare normal existing flow to each confirmed eligible provider on the same device/network in Russia. Use a small authorized sample; measure resolution time, media TTFB, completed bytes/second, total time, actual media host after redirects, codec/duration/file integrity and 429/403/timeouts. No mass traffic to community services.
- Separate SEARCH, TRACK_METADATA, PLAYLIST_ENTRIES, AUDIO_RESOLVE and AUDIO_TRANSFER. A resolver may be useful for the first four and fail the speed objective. Do not invent missing playlist or search capability. Deduplicate providers sharing upstream/failure domain.
- Only implement production candidate after verified authorization, actual schema, no new cost and measured improvement on relevant use case. Keep experimental adapter off by default, safe URL/response validation and bounded retry, fallback to current permitted flow; no secret in APK and no new hosted relay.

## Evidence scope

Public web documentation (including indexed terms), GitHub connector, root AGENTS.md, project soundo-agent-workflow skill and docs/agents/TOOLCHAIN.md read. No runtime source modifications, live media transfer, Android test, load test, or provider-owner contact. Direct endpoint data and real Russia throughput: NOT VERIFIED. This research is not a release gate or a claim that #198/#199 are complete.

## Follow-up documentation check

- The [Prexzy catalog](https://docs.prexzyapis.com/) lists `/search/soundcloud`, `/search/soundcloud-v2`, `/search/misc-soundcloude`, `/download/soundcloud` and `/download/soundcloudv2`. The documentation viewer could not open the two download endpoints. These are one service, with no independent media-transfer measurement.
- The [SIPUTZX MCP repository](https://github.com/siputzx/mcp-apisiputzx) and [terms page](https://app.siputzx.my.id/terms) were revisited. The rendered repository overview did not expose a SoundCloud schema and the terms page did not render readable content in the documentation viewer. Current schema and app-specific permission remain unverified.
- The [BTCH SDK README](https://github.com/hostinger-bot/btch-downloader) documents a SoundCloud URL resolver and an MIT SDK license. That license covers the SDK; it does not establish hosted-service quotas or rights to transfer audio. No independent search, playlist, or sustained audio speed was established.
- No provider was enabled. An authorized fixture and confirmed service allowance are needed before measuring full media transfer on the target network. The observed 60 KB/s cannot be attributed to a provider from resolver documentation alone.

## Operation verdicts — 22 December

| Provider / failure domain | Search | Track metadata | Playlist entries | Audio resolve | Audio transfer |
| --- | --- | --- | --- | --- | --- |
| Prexzy / prexzyapis.com | RESEARCH_ONLY, documented | RESEARCH_ONLY, unverified schema | RESEARCH_ONLY, unconfirmed | RESEARCH_ONLY, documented | RESEARCH_ONLY, host and permission unverified |
| SIPUTZX / siputzx.my.id | RESEARCH_ONLY, unconfirmed | RESEARCH_ONLY, unconfirmed | RESEARCH_ONLY, unconfirmed | RESEARCH_ONLY, documented previously | RESEARCH_ONLY, host and permission unverified |
| BTCH / backend1.tioo.eu.org | RESEARCH_ONLY, unconfirmed | RESEARCH_ONLY, unconfirmed | RESEARCH_ONLY, unconfirmed | RESEARCH_ONLY, SDK documented | RESEARCH_ONLY, host and permission unverified |

The three domains identify separate services, not verified independent audio
upstreams. No operation is ELIGIBLE for production. The previous device
availability check recorded three root/documentation requests, each timing
out after about 6 seconds (HTTP 000). These are not endpoint or throughput
measurements. See the device report in issue #198.

The [Prexzy documentation](https://docs.prexzyapis.com/) still advertises
keyless access. The [SIPUTZX terms page](https://app.siputzx.my.id/terms)
did not return readable terms in the documentation viewer. The
[BTCH SDK](https://github.com/hostinger-bot/btch-downloader) license covers
the SDK. Production allowance, quotas, retention and media hosts remain
unconfirmed for all three. The [SoundCloud API terms](https://developers.soundcloud.com/docs/api/terms-of-use/)
and [user terms](https://soundcloud.com/terms-of-use) also apply to the
content and access method.

Next qualification requires an authorized test recording and playlist, a
documented service allowance, and measured endpoint and media responses.
Until then, keep the existing production routing unchanged.

## Live device qualification — 25 December 2026 (`OUKITELS11526013`, Russia network)

Direct endpoint reachability, schema, and media transfer checks executed from
the connected Android device (`adb -s OUKITELS11526013 shell curl`) against
public test queries and public tracks:

| Candidate | Reachability from device | Endpoint / Transfer result | Speed / Error | Verdict |
| --- | --- | --- | --- | --- |
| Prexzy (`prexzyapis.com` / `docs.prexzyapis.com`) | Root `HTTP 200` (`2.39s`) | `/search/soundcloud?q=lofi` -> `HTTP 200`; `/search/soundcloud-v2` -> `1.69 MB` timed out at `12s`; `/search/misc-soundcloude` -> `HTTP 200` (`3.67s`) | Search works; `soundcloud-v2` heavy payload | `RESEARCH_ONLY` (no RuStore prod allowance; target is WhatsApp bots, no bulk scraping) |
| Prexzy `/download/soundcloud` (JSON) | `HTTP 200` | Returns `streams.hq` (`aac_160k` `.m3u8`) and `streams.lq` (`aac_96k` `.m3u8`) on `playback.media-streaming.soundcloud.cloud` | Same SoundCloud CDN as native resolver; no independent audio transport | `NOT ELIGIBLE` as alternative transport |
| Prexzy `/download/soundcloud?mode=audio` | `HTTP 200` (ASCII) / `HTTP 400` (Unicode) | Non-ASCII track title fails (`Invalid character in header content ["Content-Disposition"]`); ASCII track (`554484609`, `4.24 MB` `hq`, `audio/mp4`) | `TTFB 2.56s`, `TOTAL 23.61s`, `179.6 KB/s` (`lq`: `2.56 MB`, `16.95s`, `151.1 KB/s`) | `NOT ELIGIBLE` (breaks on Unicode titles; slower than parallel native HLS; no prod allowance) |
| Prexzy `/download/soundcloudv2` | `HTTP 200` (`4.56s`) | Resolves to `dl.telecdn.com` (`audio/mp4`, `3.27 MB`) | `TTFB 5.40s`, stalled at `107 B/s` (`3,234` bytes in `30s` timeout) | `REJECTED` (stalled transfer) |
| Baseline native CDN (`playback.media-streaming.soundcloud.cloud`) | `HTTP 200` | Same track (`554484609`, `aac_160k` `.m3u8`, `21` segments) | `.m3u8` `0.74s`; segment 0 (`202 KB`): `TTFB 0.16s`, `1.10s`, `183.0 KB/s` (parallel HLS runs 4–6 segments concurrently) | Active production baseline |
| SIPUTZX (`app.siputzx.my.id`) | `HTTP 000` | DNS resolving timed out after `6.0s` | `curl: (28) Resolving timed out` | `NOT ELIGIBLE` (unreachable from Russia) |
| BTCH (`backend1.tioo.eu.org`) | `HTTP 000` | DNS resolving timed out after `6.0s` | `curl: (28) Resolving timed out` | `NOT ELIGIBLE` (unreachable from Russia) |

### Qualification conclusion (#198 / #199)

- **SIPUTZX** and **BTCH** remain unreachable from the target Russia network (`HTTP 000` DNS timeout in `6s`).
- **Prexzy** is reachable, but fails production eligibility: `soundcloudv2` (`dl.telecdn.com`) stalls at `107 B/s`, `mode=audio` returns `HTTP 400` on non-ASCII track titles, JSON `streams` points back to the same `playback.media-streaming.soundcloud.cloud` CDN, transfer speed (`179.6 KB/s` single stream) does not beat the parallel native HLS pipeline (`183.0 KB/s` per segment × concurrent segments), and no RuStore production allowance is granted.
- Per #199 acceptance criteria, **no external provider runtime traffic is enabled** and existing native + `yt-dlp` routing remains unchanged.
