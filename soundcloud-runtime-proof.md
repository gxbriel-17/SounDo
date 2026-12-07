# Runtime flow

```mermaid
flowchart TD
  A[SoundCloud URL] --> B[normalize]
  B --> C[gateway attempt]
  C -->|success| D[entries]
  C -->|fail| E[api-v2 /resolve]
  E -->|success| D
  E -->|fail| F[yt-dlp fallback]
  F --> G[entries]
```

# Tested URLs

- Public playlist: `https://soundcloud.com/hymbeats/sets/hymbeats-phonk-beats`
- Requested playlist: `https://soundcloud.com/trollfas/sets/invincible` (clipboard/input blocked)
- Direct track: pending device run
- Gateway disabled: pending device run
- api-v2 failure: pending device run

# Logs

- `SC_FLOW_START`
- `SC_NORMALIZED_URL`
- `SC_GATEWAY_ATTEMPT`
- `SC_GATEWAY_SUCCESS` / `SC_GATEWAY_FAILED`
- `SC_API_RESOLVE_ATTEMPT`
- `SC_API_RESOLVE_SUCCESS` / `SC_API_RESOLVE_FAILED`
- `SC_YTDLP_FALLBACK_START`
- `SC_YTDLP_EXIT_CODE`
- `SC_FLOW_RESULT`
- `SC_CLIENT_ID_CACHE_HIT`
- `SC_CLIENT_ID_DISCOVERY`
- `SC_CLIENT_ID_REFRESH`
- `SC_CLIENT_ID_INVALIDATED`

Observed on device:

- `SC_FLOW_START url=https://soundcloud.com/hymbeats/sets/hymbeats-phonk-beats`
- `SC_GATEWAY_FAILED reason=empty_or_disabled`
- `SC_API_RESOLVE_FAILED reason=SoundCloud client_id missing`
- `SC_YTDLP_FALLBACK_START`
- `SC_ROUTE_ACTIVATE strategy=BYEDPI_SC_01 engine=BYEDPI proxy=true`
- `SC_PLAYLIST_BYEDPI_READY proxy=socks5h://127.0.0.1:10800`

# Failover tests

- gateway enabled
- gateway disabled
- api-v2 401
- api-v2 403
- api-v2 timeout
- yt-dlp fallback

# Remaining risks

- `client_id missing` blocked the playlist path before success.
- Requested `invincible` URL could not be pasted cleanly on-device.
- Direct track and failover matrix still need a clean rerun.

# Credential pipeline

- Before: `BuildConfig.SOUNDCLOUD_CLIENT_ID=""`
- After: app `BuildConfig` still exposes only `SOUNDCLOUD_CLIENT_ID`; `SOUNDCLOUD_CLIENT_SECRET` is no longer injected into the APK
- Current workspace source check: `SC_CLIENT_ID_SOURCE_PRESENT=false`
- Runtime-safe log added: `SC_CLIENT_ID_PRESENT=true/false`
