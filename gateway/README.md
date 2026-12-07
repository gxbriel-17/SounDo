# SoundCloud Metadata Gateway

Server-side gateway for SoundCloud metadata. Android calls this service for search, URL resolve, tracks, and playlist entries. SoundCloud `client_secret` stays only on the gateway.

## Environment

```powershell
$env:SOUNDCLOUD_CLIENT_ID="..."
$env:SOUNDCLOUD_CLIENT_SECRET="..."
$env:PORT="8787"
npm start --prefix gateway
```

Optional:

```powershell
$env:SOUNDCLOUD_API_BASE_URL="https://api.soundcloud.com"
$env:SOUNDCLOUD_AUTH_BASE_URL="https://secure.soundcloud.com"
```

## Endpoints

- `GET /health`
- `GET /soundcloud/search?q=...`
- `GET /soundcloud/resolve?url=...`
- `GET /soundcloud/tracks/{urn}`
- `GET /soundcloud/playlists/{urn}`
- `GET /soundcloud/playlists/{urn}/tracks`

All SoundCloud responses are normalized before returning to Android.
