# Regression Recovery

Last updated: 2026-08-23

## Current focus

Restore lost connections after architecture recovery without rewriting the working downloader.

## Status

- [x] Playlist flat queue restored.
- [x] Metadata prefetch restored with bounded concurrency.
- [x] Route fallback restored for failed active route.
- [x] Playlist session keeps a recovered working route after fallback.
- [x] Playlist flat resolve now tries a route chain instead of stopping after one failed fallback.
- [~] Route selection now avoids failed default routes when a non-failed profile exists; fresh device proof showed `source=fallback_profile`, but route quality still depends on stored profile state.
- [~] Metadata prefetch now has route fallback and session memory for successful fallback routes; latest build is installed, final post-install log proof is still pending.
- [x] Library track click restored to internal Media3 player.
- [x] Mini player and fullscreen Playback screen reconnected to `PlayerRepository.state`.
- [~] Artwork pipeline restored for new metadata via yt-dlp thumbnail plus oEmbed fallback, and cache now tries resized artwork variants before giving up.
- [ ] Existing downloaded rows without artwork need optional metadata/artwork repair.
- [ ] Re-run playlist download and verify `LIBRARY_TRACK_UPSERT artworkLocal=true`.
- [ ] Re-run playlist download and verify prefetch starts on `SESSION_ACTIVE_ROUTE`, not a failed default route.

## Latest device evidence

- Playlist preview for `https://soundcloud.com/kiozome/sets/chill-phonk` resolved to `Chill/PHONK` with `500 треков`; the top explicit `Скачать` CTA is visible before the preview list.
- Player regression is cleared: Library click reaches `PlayerRepository`, fullscreen opens, and Media3 notification receives title/artist.
- Route fallback is proven for a metadata timeout: `BYEDPI_SC_01` failed, then `BYEDPI_SC_02` succeeded and was retained for the playlist session.
- Playlist flat resolve fallback chain is proven: `TPWS_SC_01` failed, `BYEDPI_SC_04` failed to start, then `BYEDPI_SC_03` resolved `Chill/PHONK` with 500 entries.
- A later run showed `BYEDPI_SC_01` could resolve the flat playlist, but metadata prefetch on it timed out and fell back to `BYEDPI_SC_02`; route memory for subsequent prefetch items was added after that finding.
- Artwork metadata is proven (`thumbnail=true`), but local artwork cache is not yet accepted because the required `ARTWORK_DOWNLOAD_SUCCESS` -> `LIBRARY_TRACK_UPSERT artworkLocal=true` chain has not been captured.
- Current installed APK includes the prefetch route-memory fix; run one more playlist resolve/download sample to capture post-install `SC_PLAYLIST_METADATA_PREFETCH_START` using the recovered prefetch route.

## Do not regress

- Do not replace `PlaylistDownloadOrchestrator` with a simple per-track resolve loop.
- Do not run route benchmark before playlist queue creation.
- Do not use Android `ACTION_VIEW` for normal Library playback.
- Do not treat placeholder flat titles like `Track 1` as final metadata.
