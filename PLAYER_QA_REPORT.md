# Player QA Report

Last updated: 2026-08-23

## Current Status

- [x] Fullscreen player opens from Library via internal `PlayerRepository`.
- [x] Media3 playback starts from local files.
- [x] Mini player is driven by `PlayerRepository.state`.
- [x] Waveform is visible.
- [x] Progress updates while playback is active.
- [x] Artwork pipeline restored for existing duplicate MediaStore rows.
- [x] Fullscreen player loads local artwork from disk.
- [x] Media notification receives artwork.
- [x] Previous/Next/Play/Pause/Shuffle/Repeat verified on real device.
- [x] Waveform cache hit verified.
- [~] First waveform generation is background, but still expensive for uncached tracks.
- [~] No formal main-thread trace captured yet.

## Required Device Evidence

- `PLAYER_ARTWORK_REQUEST ... result=true`
- `PLAYER_ARTWORK_DATA_READ ... success=true`
- `PLAYER_ARTWORK_LOAD_SUCCESS dataSource=DISK`
- `MEDIA_NOTIFICATION_METADATA ... artwork=true`
- `MEDIA_NOTIFICATION_ARTWORK_READY`
- `PLAYER_PLAY_PAUSE isPlaying=false/true`
- `PLAYER_NEXT index=2`
- `PLAYER_PREVIOUS index=1`
- `PLAYER_SHUFFLE_TOGGLE enabled=true`
- `PLAYER_REPEAT_MODE mode=ALL`
- `PLAYER_REPEAT_MODE mode=ONE`
- `WAVEFORM_CACHE_HIT ... durationMs=5`
- `PLAYER_WAVEFORM_READY bars=300 totalMs=8`

## Device Evidence

Device: `OUKITELS11526013`

Build: `:app:assembleDebug`, installed with `adb install -r`.

Observed on 2026-08-23:

- Room rows for `flexin`, `flexin (1)`, `flexin (2)`, `JUNGLE`, and `JUNGLE (1)` contain `localArtworkUri=file:///data/user/0/com.codex.soundclouddownload/files/artwork/...`.
- Fullscreen artwork uses local disk data: `PLAYER_ARTWORK_LOAD_SUCCESS dataSource=DISK`.
- Returning to a previous artwork uses memory cache: `PLAYER_ARTWORK_LOAD_SUCCESS dataSource=MEMORY_CACHE`.
- Notification gets large artwork: `MEDIA_NOTIFICATION_METADATA title="flexin" artist="driver" artwork=true`.
- Cached waveform opens fast: `WAVEFORM_CACHE_HIT durationMs=5`, `PLAYER_WAVEFORM_READY totalMs=8`.
- One uncached waveform generation was observed in background: `WAVEFORM_GENERATION_DONE durationMs=17329 bars=300`.

## Notes

- The placeholder artwork regression was caused by duplicate MediaStore rows losing metadata/artwork during sync, plus artwork cache downloads timing out on direct SoundCloud image requests.
- `LibraryRepository` now preserves artwork/source metadata across duplicate display names such as `flexin`, `flexin (1)`, `flexin (2)`.
- Artwork cache now tries the active network route and backup route before direct fallback.
- Remaining player performance risk is first-time waveform generation for uncached tracks.
