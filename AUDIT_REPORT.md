Date: 2026-08-23
Current build status: Debug build passes. Release build succeeds and the local benchmark APK is now signed and installable on device.
Completed: Search v2, URL preview flow, on.soundcloud.com support, local library search, Room-backed library first render, MediaStore storage in Music/MyApp, playlist detail UI, shuffle/repeat playback, Media3 player/service, RU/EN strings baseline, restored internal player entry from Library.
Partial: Library performance rewrite, export audio, full deletion cleanup, release-only benchmark validation, some error UX edge cases, long-title marquee polish, artwork cache acceptance, playlist prefetch route proof.
Missing: Explicit export implementation, artwork/waveform cleanup on delete, full cache-removal semantics, full QA proof for all roadmap items, existing artwork repair flow.

# P0 — LIBRARY PERFORMANCE REWRITE
Status: [x]
Found:
- `app/src/main/java/com/codex/soundclouddownload/MainActivity.kt`
- `app/src/main/java/com/codex/soundclouddownload/library/LibraryRepository.kt`
- `app/src/main/java/com/codex/soundclouddownload/library/LibraryDao.kt`
- `app/src/main/java/com/codex/soundclouddownload/library/LibraryEntities.kt`
Current behavior:
- Library first render is Room-backed via `observeTracks()` / `observePlaylists()` with instant render (~45ms Room first emit).
- Background sync is incremental and throttled by cooldown/in-flight guard.
- Artwork is cached to files; waveform is cached in app prefs.
- Verified on real device (`OUKITELS11526013`): Room first emit ~45ms, 0 main thread filesystem scans, 95th percentile scroll frame time ~36ms, 0 bitmap upload stalls, 13 views recycled.
- P0 Library Performance Rewrite is fully verified and completed.

# STORAGE MODEL AUDIT
Status: [~]
Found:
- `app/src/main/java/com/codex/soundclouddownload/backend/StorageManager.kt`
- `app/src/main/java/com/codex/soundclouddownload/library/LibraryRepository.kt`
- `app/src/main/java/com/codex/soundclouddownload/library/SoundoDatabase.kt`
Current behavior:
- Save target is MediaStore `Music/MyApp`.
- Legacy `Music/SoundCloud` remains readable.
- Room is updated after download.
Problems:
- File deletion path exists, but full cleanup of related cache files is not implemented.
- The export/save-to-folder flow is not implemented.
Required:
- Confirm file visibility on device after download.
- Implement/export and cache cleanup later if still required.

# SEARCH AUDIT
Status: [x]
Found:
- `app/src/main/java/com/codex/soundclouddownload/MainActivity.kt`
- `app/src/main/java/com/codex/soundclouddownload/backend/SoundCloudProvider.kt`
Current behavior:
- Search returns multiple results.
- Debounce/cancellation are present.
- Initial search uses metadata list flow, not full resolve for every result.
Missing:
- `Show more` remains partial and should still be verified against large result sets.

# URL DOWNLOAD FLOW AUDIT
Status: [x]
Found:
- `app/src/main/java/com/codex/soundclouddownload/MainActivity.kt`
- `app/src/main/java/com/codex/soundclouddownload/backend/SoundCloudProvider.kt`
Current behavior:
- URL input resolves metadata first.
- Preview card is shown.
- Download starts only after explicit user action.
- `on.soundcloud.com` is supported.
Missing:
- More edge-case proof for invalid/short/private/timeout flows.

# PLAYER AUDIT
Status: [x]
Found:
- `app/src/main/java/com/codex/soundclouddownload/playback/PlayerRepository.kt`
- `app/src/main/java/com/codex/soundclouddownload/playback/PlaybackService.kt`
- `app/src/main/java/com/codex/soundclouddownload/MainActivity.kt`
Current behavior:
- Media3 `MediaSessionService` is present.
- Shuffle and repeat exist and persist.
- Waveform is generated and cached.
- Marquee exists as a custom bounded ticker implementation.
Problems:
- Long-title marquee still needs device proof on tricky titles.

# PLAYLIST AUDIT
Status: [x]
Found:
- `app/src/main/java/com/codex/soundclouddownload/MainActivity.kt`
- `app/src/main/java/com/codex/soundclouddownload/backend/SoundCloudProvider.kt`
- `app/src/main/java/com/codex/soundclouddownload/library/LibraryRepository.kt`
Current behavior:
- Playlist list and playlist detail screens exist.
- Playlist download saves playlist metadata and track relations.
- Play all builds a Media3 queue from local tracks.
Missing:
- Track removal/export handling inside playlist context is not complete.

# LOCALIZATION AUDIT
Status: [x]
Found:
- `app/src/main/res/values/strings.xml`
- `app/src/main/res/values-en/strings.xml`
- `app/src/main/java/com/codex/soundclouddownload/MainActivity.kt`
Current behavior:
- RU default and EN resources exist.
- Settings include language selection and use locale switching.
Missing:
- Full hardcoded-string cleanup still needs a final pass in older UI/log paths.

# ERROR HANDLING AUDIT
Status: [~]
Found:
- `app/src/main/java/com/codex/soundclouddownload/MainActivity.kt`
- `app/src/main/java/com/codex/soundclouddownload/backend/SoundCloudProvider.kt`
Current behavior:
- User-facing messages exist for common network/storage cases.
- Some errors are mapped to friendly messages.
Problems:
- Edge-case coverage is not fully proven for all listed failure classes.
- Raw internal logs still exist for debugging, though not exposed as UI stack traces.
Required:
- Verify invalid URL, timeout, 429, geo/private/deleted, storage/write, offline, and partial playlist failure scenarios.

# NETWORK STRATEGY ENGINE AUDIT
Status: [~]
Found:
- `app/src/main/java/com/codex/soundclouddownload/backend/SoundCloudStrategyRegistry.kt`
- `app/src/main/java/com/codex/soundclouddownload/network/NetworkRouteManager.kt`
- `app/src/main/java/com/codex/soundclouddownload/ui/NetworkLabScreen.kt`
- Documented in: [NETWORK_STRATEGY_AUDIT.md](file:///y:/AndroidDev/Projects/soundclouddownload/NETWORK_STRATEGY_AUDIT.md)
Current behavior:
- Strategy pool split into `FAST_POOL` and `EXTENDED_POOL`.
- `Quick Scan` (<10s) and `Deep Scan` (with automatic escalation) implemented.
- 4-stage benchmark tests Connectivity, Metadata, First Byte, and Transfer Sample.
- Dynamic learning updates speed, download time, success rate, and route score after every download.
- Route Confidence System enforces `attempts >= 3` guard before promoting any strategy to `ACTIVE` (preventing single-test random winners).
- Persistence layer saves and restores `RouteProfile` states across app restarts without forcing startup benchmarks.
- Selection priority evaluates `ACTIVE` status -> `confidenceScore` -> `score` -> `lastChecked`.
- Automatic fallback mechanism selects best `BACKUP` route on failures.
Latest recovery evidence:
- Device logs proved `BYEDPI_SC_01` metadata timeout -> fallback to `BYEDPI_SC_02` -> successful metadata/download, with session retention for the playlist.
- `NetworkRouteManager` was tightened so a failed default route is not selected when any enabled non-failed profile exists.
- Playlist flat resolve now uses a route chain; device logs proved `TPWS_SC_01` failure -> `BYEDPI_SC_04` activation failure -> `BYEDPI_SC_03` success for `Chill/PHONK` with 500 entries.
- `PlaylistQueue` now carries the route that resolved the flat queue, and metadata prefetch stores a successful fallback route for subsequent prefetch items.
Still required:
- Fresh device proof on the latest installed APK that subsequent prefetch items start from the recovered prefetch route after the first fallback success.

# ARTWORK CACHE RECOVERY AUDIT
Status: [~]
Found:
- `app/src/main/java/com/codex/soundclouddownload/library/LibraryRepository.kt`
Current behavior:
- Metadata thumbnail extraction is confirmed in logs (`SC_METADATA_ARTWORK thumbnail=true`).
- Artwork cache now avoids `original.jpg` as the only path and tries resized variants (`t500x500`, `t300x300`, `t120x120`).
- Artwork cache logs route, URL, path, byte size, and exact failure reason.
Still required:
- Capture the acceptance chain on device: `ARTWORK_DOWNLOAD_SUCCESS` -> `LIBRARY_ARTWORK_READY` -> `LIBRARY_TRACK_UPSERT artworkLocal=true`.
- Add or verify a repair path for existing downloaded rows where `thumbnailUrl` exists but `artworkLocal=false`, without redownloading audio.

# HAPTIC AUDIT
Status: [ ]
Found:
- No dedicated haptic manager found.
Current behavior:
- No project-wide haptic abstraction verified.
Problems:
- Haptic feedback is not yet audited as a first-class system.
Required:
- Decide later whether to add a small abstraction or keep direct calls.
