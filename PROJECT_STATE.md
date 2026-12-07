# Soundo Project State

Last updated: 2026-08-23

## Purpose

This file is the short handoff note for future AI agents. Use it together with:

- `PROJECT_ROADMAP.md` for the release checklist.
- `AUDIT_REPORT.md` for audit evidence and known gaps.
- `QA_CHECKLIST.md` for manual verification status.
- `ADB_AGENT_CHEATSHEET.md` for ADB commands, log filters, and device verification rules.
- `NETWORK_ENGINE_BENCHMARK.md` for Static vs Adaptive route benchmark proof.

## Current Focus

P0 release hardening for the SoundCloud downloader/archive app:

- keep Library fast and Room-backed;
- keep playlist downloads stable for large playlists;
- preserve real `title / artist / artwork` metadata;
- avoid repeated full metadata/format resolve for every playlist track;
- keep downloaded files visible via MediaStore under `Music/MyApp`.

## Recently Completed

- Playlist download no longer relies only on flat playlist metadata when it is `Track N`.
- Download path can merge yt-dlp `.info.json` metadata after the audio download.
- Placeholder duplicates like `Unknown Artist - Track 13.m4a` are repaired:
  - old MediaStore item is deleted;
  - Room row is marked `NOT_DOWNLOADED`;
  - track is downloaded again and saved with real metadata.
- Mini-player stale track cleanup was added for repaired/deleted placeholder URIs.
- Playlist metadata prefetch was added with a bounded rolling window.
- Prefetch parser handles yt-dlp warning text before JSON.
- Fast playlist download now rejects invalid accelerated outputs:
  - if `skipLazyFormatResolve=true` produces a non-audio / zero-duration / tiny / `.ytdl` file, cache output is deleted;
  - that one track is retried through full lazy metadata/format resolve instead of being saved to Library.
- `NetworkRouteManager` was added for P1 route optimization groundwork:
  - first launch still uses default route immediately, no startup benchmark;
  - current default is `BYEDPI_SC_01`;
  - download logs now include route strategy instead of `UNKNOWN`;
  - per-track route stats are recorded as `SC_ROUTE_RESULT`.
- Manual route benchmark is now wired through Settings / Network Lab:
  - compares `BYEDPI_SC_01/02/03/04` and `TPWS_SC_01`;
  - measures metadata latency, first-byte latency, short sample speed, reliability, and score;
  - is disabled while a playlist download is active because it restarts BYEDPI/TPWS between strategies.
- Safe auto route search is implemented:
  - delayed after app start;
  - skipped while a download is active;
  - skipped on cooldown;
  - never blocks first launch or the first user download.
- Network Engine architecture and implementation are in place, but real-world effectiveness is not proven yet:
  - run `NETWORK_ENGINE_BENCHMARK.md` before marking the engine release-complete;
  - compare static `BYEDPI_SC_01` vs adaptive quick/deep route selection on the same dataset.
- Automatic Route Discovery is now part of the normal download pipeline:
  - `NetworkRouteManager.selectRouteForDownload()` runs bounded quick discovery only when no usable route profile exists;
  - if discovery times out or finds no winner, download falls back to `DEFAULT_ROUTE`;
  - search/preview should not run first-use benchmark;
  - Network Lab remains an advanced manual diagnostics/recovery screen, not the normal user path.
- Current playlist item metadata is hydrated before download when flat playlist data is a placeholder (`Track N`, unknown artist, or no artwork), while already-downloaded skips still avoid network.
- Release APK builds and installs on the connected device.

## Important Implementation Notes

- Do not reintroduce full `fetchMetadata()` / format resolve for every playlist item.
- `downloadPlaylist()` should keep using lightweight queue entries and lazy download.
- `skipLazyFormatResolve=true` is intentional for batch playlist download.
- `.info.json` is a fallback for missing/placeholder metadata, not a reason to do full resolve everywhere.
- Prefetch must stay bounded. Avoid launching metadata jobs for every skipped item.
- Gateway may be unavailable without credentials; do not spam gateway calls per track.
- Library first render must come from Room, with MediaStore sync in the background.

## Device Proof From Latest Work

Observed on real device via ADB logs/UI dumps:

- Bad old row: `Unknown Artist - Track 13.m4a`.
- Repair log: `SC_PLAYLIST_ITEM_REPAIR_METADATA index=13`.
- New saved file: `eversince - WE$T WOOD$.m4a`.
- Library displayed real rows such as:
  - `WE$T WOOD$ / eversince`
  - `Playboi Carti - Magnolia (Acrylo Remix) / Xolibite`
- `chill-phonk` verification after the fast-path guard:
  - bad old MediaStore item `kushface ☤ - SWERVIN'.ytdl.mp3`, 69 bytes, was deleted manually;
  - new save for the same playlist item became `kushface ☤ - SWERVIN'.m4a`, AAC/M4A, with thumbnail URL;
  - subsequent saves included `caspian rose - I FORGOT TO MENTION.m4a`, `Inteus - Ignorance & Power w_ Sheltr.m4a`, and `SHELTR. - NERVE ENDINGS.m4a`;
  - Library UI showed real title/artist rows for the newly saved tracks.
- `chill-phonk` route verification after `NetworkRouteManager`:
  - warmup logged `SC_ROUTE_SELECT strategy=BYEDPI_SC_01 source=default`;
  - first new post-install download logged `SC_DOWNLOAD_START ... strategy=BYEDPI_SC_01`;
  - route stats logged `SC_ROUTE_RESULT strategy=BYEDPI_SC_01 success=true downloadMs=63184 bytes=2981259 avgSpeedBps=47183 successRate=100 score=54 status=ACTIVE`;
  - conclusion: metadata prefetch works, but current bottleneck is stream/first-byte/download route latency, not metadata.
- Route benchmark / metadata hydration verification after latest release install:
  - app selected stored route without blocking startup: `SC_ROUTE_SELECT strategy=BYEDPI_SC_01 source=profile`;
  - auto benchmark skipped on cooldown after the first attempt: `SC_ROUTE_AUTOBENCHMARK_SKIP reason=cooldown`;
  - first accidental auto benchmark exposed false bind failures after stopping/starting engines too quickly; `NetworkRouteManager` now waits briefly between route engine restarts and logs benchmark error details;
  - playlist item 110 hydrated correctly before download: `SC_PLAYLIST_METADATA_CURRENT_USE index=110 title="feinin" artist="hymbeats" thumbnail=true`;
  - saved real metadata files: `hymbeats - feinin.m4a` and `Vedebe - Longer.m4a`;
  - route stats from those downloads: about 24s for 7.0 MB and 28s for 3.3 MB on `BYEDPI_SC_01`;
  - conclusion: placeholder title/artist/artwork regression is fixed for current downloads; clean manual benchmark for `BYEDPI_SC_02/03/04` and `TPWS_SC_01` is still pending until the active playlist queue is finished or paused.
- Artwork local cache can still time out (`LIBRARY_ARTWORK_CACHE_FAILED ... Read timed out`). The download path stores the thumbnail URL, so Library can show artwork online/cache-later, but local artwork retry/pinning remains a follow-up.
- Remaining stale UI note: bottom mini-player may still show an old restored `Track 13 / Unknown Artist` playback state. This is not evidence that new downloads are missing metadata; it should be cleaned by rebuilding/restoring the player queue from Room metadata.

## Cleanup Policy

Do not keep one-off ADB artifacts in the repository root.

Deleted in the latest cleanup:

- root `*.png`, `*.xml`, `*.log`, `*.txt`, `*.db`;
- root one-off QA scripts like `test_*.py`, `run_*.py`, `capture_*.py`;
- old `audit-ui-*` folder/zip.

The repository had no `.gitignore`, and Gradle/build outputs appear to be tracked already. Do not mass-remove tracked `.gradle`, `app/build`, `app/.cxx`, or `build` without an explicit cleanup task because that is a large index change.

## Next Recommended Step

Let the current `https://soundcloud.com/kiozome/sets/chill-phonk` playlist continue unless the user explicitly asks to stop it.

After the active queue is finished or intentionally paused:

1. Follow `NETWORK_ENGINE_BENCHMARK.md`.
2. Record Static baseline on `BYEDPI_SC_01`.
3. Verify first-use automatic discovery from the normal Download flow without opening Network Lab.
4. Open Settings / Network Lab and run Quick Scan as an advanced/manual comparison.
5. Compare `SC_ROUTE_BENCHMARK_RESULT` for `BYEDPI_SC_01/02/03/04` and `TPWS_SC_01`.
6. Confirm `SC_ROUTE_BENCHMARK_WINNER` and then download the same sample to verify `SC_ROUTE_RESULT` improves versus `BYEDPI_SC_01`.
7. Run Deep Scan only if Quick Scan is slow/unstable or finds no useful route.
8. If clean, update `PROJECT_ROADMAP.md` and `AUDIT_REPORT.md`.
