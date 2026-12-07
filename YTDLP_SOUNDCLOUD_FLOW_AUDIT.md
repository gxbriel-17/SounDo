# YT-DLP SoundCloud Flow Audit

Last updated: 2026-08-23

Scope: audit only. No playlist, player, storage, or UI redesign decisions are made here.

## Summary

The current app does not use raw `ProcessBuilder` directly. It uses `youtubedl-android` through `YoutubeDL.getInstance().getInfo(...)` and `YoutubeDL.getInstance().execute(...)`, wrapped by `YtDlpRuntimeManager`.

However, every metadata/download operation is still a heavy yt-dlp operation behind that wrapper. For SoundCloud, yt-dlp's extractor internally talks to SoundCloud API endpoints such as `api-v2.soundcloud.com`, including client-id handling. So replacing "HTML parsing" with "SoundCloud API" is not the real next step unless we intentionally build our own API metadata layer outside yt-dlp.

Current blocker after the 500-track playlist test is most likely route/network usability, not playlist orchestration.

## Current Data Flow

### Playlist Resolve

Entry point:

- `SoundCloudProvider.fetchPlaylistEntries(...)`

Flow:

1. Try `SoundCloudGatewayMetadataProvider.fetchPlaylistEntries(...)`.
2. If gateway has no usable result, normalize URL.
3. Run yt-dlp with:
   - `--flat-playlist`
   - `--dump-single-json`
   - `--force-ipv4`
   - SoundCloud headers
   - optional `--proxy`
4. Parse `entries`.
5. Build `SoundCloudPlaylistEntry` with:
   - title if flat extractor returned it;
   - url/webpage_url;
   - id;
   - uploader/channel;
   - thumbnail;
   - duration.

Important: flat playlist entries are queue seeds, not guaranteed final metadata.

Existing evidence:

- `SC_PLAYLIST_FLAT_START`
- `SC_PLAYLIST_FLAT_RESULT title="..." entries=500`

### Track Metadata

Entry point:

- `SoundCloudProvider.fetchMetadata(...)`
- internal: `fetchMetadataInternal(...)`

Flow:

1. Normalize URL.
2. If explicit proxy is passed, use that route directly.
3. Otherwise try direct route, then cached/registered strategies.
4. Build `YoutubeDLRequest`.
5. Call `YtDlpRuntimeManager.getInfo(...)`.
6. Convert `VideoInfo` into `SoundCloudMetadata`.
7. Extract:
   - title;
   - uploader;
   - id;
   - duration;
   - thumbnail;
   - formats.
8. If thumbnail is missing, fallback to SoundCloud oEmbed thumbnail request.

Existing evidence:

- `SC_METADATA_ARTWORK thumbnail=true source=yt_dlp`
- `SC_METADATA_OEMBED_ARTWORK_FAIL ...` when fallback fails

### Metadata Prefetch

Entry point:

- `PlaylistDownloadOrchestrator.prefetchWindow(...)`
- `fetchPrefetchMetadata(...)`
- `metadataFor(...)`

Flow:

1. Playlist queue is created first.
2. Current track downloads.
3. Upcoming tracks are resolved in background with bounded concurrency.
4. Prefetched metadata is stored in `metadataCache`.
5. Current track start checks cache first.
6. If cache is ready, uses it immediately.
7. If not ready, does a bounded wait, then falls back to single-track resolve.

Existing evidence:

- `SC_PLAYLIST_METADATA_PREFETCH_START`
- `SC_PLAYLIST_METADATA_PREFETCH_DONE`
- `SC_PLAYLIST_METADATA_PREFETCH_USE metadataReady=true/false`
- `SC_METADATA_PREFETCH_STATUS`

This confirms the app does not fully resolve all 500 tracks before starting downloads.

### Audio Download

Entry point:

- `SoundCloudProvider.downloadTrack(...)`

Flow:

1. Uses metadata `webpageUrl` or normalized URL.
2. Builds `YoutubeDLRequest`.
3. Adds:
   - output template;
   - `--extract-audio`;
   - selected format or `bestaudio/best`;
   - optional audio output format;
   - SoundCloud/network headers;
   - optional `--proxy`.
4. Calls `YtDlpRuntimeManager.execute(...)`.
5. Receives progress callback.
6. Finds temp file.
7. Inspects codec.
8. Saves final file through `StorageManager`.

Existing evidence:

- `Starting SoundCloud download for ... (proxy=...)`
- `yt-dlp download finished`
- `Audio file codec inspection`

### Runtime Execution Model

Entry point:

- `YtDlpRuntimeManager`

Important behavior:

- `YoutubeDL` and `FFmpeg` are initialized once.
- A bundled `yt-dlp` binary is deployed from `res/raw/ytdlp`.
- `getInfo(...)` and `execute(...)` are serialized behind `executionGate`.

Implication:

Even if playlist prefetch launches multiple coroutines, actual yt-dlp operations are serialized by `YtDlpRuntimeManager`. This avoids runtime corruption, but it also means metadata prefetch cannot become truly parallel while using this single serialized yt-dlp runtime.

This is likely one reason metadata operations can still create queue pressure, even with bounded prefetch.

## What yt-dlp Is Actually Doing For SoundCloud

For SoundCloud, yt-dlp's extractor already uses SoundCloud API behavior internally:

- resolves SoundCloud URLs;
- handles client id extraction/refresh;
- calls SoundCloud API endpoints;
- extracts playlist entries;
- extracts stream formats;
- exposes thumbnail/artwork fields.

So the current system is already indirectly using SoundCloud API through yt-dlp.

The important question is not "API vs HTML". The important question is:

1. Do we need a lighter app-owned metadata API layer for queue display?
2. Or is the bottleneck the actual audio stream route?

## Known Bottleneck Candidates

### Candidate A: Playlist Resolve

Current evidence says this is not the primary blocker.

Reason:

- 500-track flat queue is created successfully.
- Queue appears before full metadata/download.

Risk remains:

- if route is bad, playlist resolve through yt-dlp can still timeout.

### Candidate B: Per-Track Metadata

Likely contributor.

Reasons:

- each missing metadata item uses yt-dlp `getInfo`;
- `YtDlpRuntimeManager` serializes calls;
- SoundCloud metadata may be route-sensitive;
- when route degrades, many metadata calls fail.

But recent logs show metadata prefetch can produce real title/artist/artwork, so the architecture is working when route is usable.

### Candidate C: Artwork Download

Partially solved, still needs validation.

Current design:

- metadata gets thumbnail URL through yt-dlp/oEmbed;
- `LibraryRepository.cacheArtwork(...)` caches local image;
- local artwork is used by Library/Player/notification.

Failure mode:

- thumbnail exists but image request times out through a route.

This is network-route dependent, not metadata extraction dependent.

### Candidate D: Audio Stream Download

Most likely final bottleneck.

Reason:

- metadata may succeed, but `sndcdn.com` audio stream can still fail or be slow.
- API metadata optimization will not fix slow first byte or stream transfer.

This must be measured separately from metadata.

### Candidate E: Route Usability

Current main blocker.

The last 500-track test showed:

- playlist queue works;
- prefetch starts;
- duplicate skip works;
- route fallback/blacklist works;
- then all available routes become unusable and 498 tracks fail.

Conclusion:

Proxy process startup is not enough. A route is only usable if real SoundCloud metadata and preferably audio first-byte works through it.

## Required Measurements

For a 500-track playlist, log these timings separately:

1. Playlist resolve time
   - start: URL accepted
   - end: `SC_PLAYLIST_FLAT_RESULT`

2. First metadata time
   - start: first `SC_PLAYLIST_METADATA_PREFETCH_START`
   - end: first `SC_PLAYLIST_METADATA_PREFETCH_DONE`

3. Metadata wait at track start
   - `SC_PLAYLIST_METADATA_PREFETCH_USE metadataReady=true`
   - vs `metadataReady=false`

4. Artwork time
   - `ARTWORK_DOWNLOAD_START`
   - `ARTWORK_DOWNLOAD_SUCCESS/FAILED`

5. Audio first byte
   - first progress callback with bytes > 0

6. Audio download duration
   - `DOWNLOAD start`
   - `yt-dlp download finished`

7. Route operation result
   - operation=`METADATA`
   - operation=`PREFETCH_METADATA`
   - operation=`ARTWORK`
   - operation=`DOWNLOAD`

## Decision Matrix

### A. Add SoundCloud API metadata layer

Useful if:

- most time is spent in yt-dlp metadata calls;
- route is stable for API but yt-dlp startup/getInfo overhead dominates;
- we only need title/artist/artwork/duration for queue cards.

Not useful if:

- audio stream first byte/download is the bottleneck;
- routes fail for both API and stream hosts.

Risk:

- client_id maintenance;
- API changes;
- duplicated extractor logic.

### B. Replace current yt-dlp usage with a different embedded/library integration

Current app already uses `youtubedl-android`, not raw `ProcessBuilder`.

Useful if:

- a different integration removes `executionGate` serialization safely;
- it provides lower-overhead metadata calls;
- it supports the same proxy routing and bundled yt-dlp update model.

Risk:

- APK size;
- Python/runtime compatibility;
- proxy behavior regression;
- destabilizing a pipeline that already works.

### C. Continue Network Route Optimization

Most likely next step.

Needed because:

- route process startup currently does not prove SoundCloud usability;
- metadata and audio stream can fail differently;
- playlist failure pattern points at network route exhaustion.

Required:

- route health check before promotion;
- per-operation route stats;
- session blacklist;
- first-byte probe.

### D. No major data-flow change

Valid if measurements show:

- playlist resolve is fast;
- metadata prefetch mostly hits before track start;
- audio stream dominates total time.

Then the correct work is route/transport tuning, not SoundCloud API rewrite.

## Current Recommendation

Do not replace yt-dlp yet.

Next engineering step should be measurement, then route health validation:

1. Measure playlist resolve, metadata, artwork, first byte, and audio download separately.
2. Make route activation require real SoundCloud metadata success.
3. Add optional short audio first-byte probe.
4. Only if metadata remains dominant after healthy-route selection, consider a lightweight SoundCloud API metadata cache layer for queue display.

## Open Risks

- `YtDlpRuntimeManager.executionGate` serializes all yt-dlp metadata/download work. This protects the runtime but limits true metadata parallelism.
- Metadata prefetch can only hide latency if it gets runtime time while current download is not monopolizing the same execution gate.
- A route can pass metadata but fail audio CDN. Audio first-byte must be measured separately.
- A route can start a local proxy but die later. Route health should include lifecycle checks.

