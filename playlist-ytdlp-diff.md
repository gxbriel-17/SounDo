# playlist-ytdlp-diff

## 22 Aug
- URL: `cleanUrl`
- Command: `SoundCloudProvider.fetchPlaylistEntries(...)`
- Options: `--flat-playlist --dump-single-json --skip-download --force-ipv4 --socket-timeout 20 --geo-bypass --geo-bypass-country US --user-agent ... --add-header Referer:https://soundcloud.com/`
- Proxy: `--proxy activeProxy` when present
- Client ID: none in this call
- Cookies: none visible in this call
- Result: `SoundCloudGatewayMetadataProvider.fetchPlaylistEntries(...)` first, then yt-dlp fallback to parse `entries`

## Current
- URL: `playlistUrl`
- Command: `PlaylistDownloadOrchestrator.resolvePlaylistViaYtDlp(...)`
- Options: `--flat-playlist -J --proxy activeProxy`
- Proxy: `--proxy activeProxy`
- Client ID: none
- Cookies: none
- Result: direct yt-dlp playlist JSON only; no extra extractor headers/options

## Delta
- Lost: `--dump-single-json`
- Lost: `--skip-download`
- Lost: `--force-ipv4`
- Lost: `--socket-timeout`
- Lost: `--geo-bypass`
- Lost: `--geo-bypass-country US`
- Lost: `--user-agent`
- Lost: `--add-header Referer:https://soundcloud.com/`
- Gateway base is empty in current `BuildConfig`, so gateway path returns `null`
