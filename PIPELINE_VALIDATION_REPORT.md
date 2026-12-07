# Pipeline Validation Report

Last updated: 2026-08-23

Task: simplify and validate the current SoundCloud download pipeline without adding a new API, replacing yt-dlp, or redesigning downloader architecture.

## Verdict

Keep the current yt-dlp pipeline.

The smallest required change is not a new SoundCloud API layer. The current blocker is network route validation and long-session route reliability.

The current 500-track test proves:

- playlist resolve works;
- flat queue works;
- metadata prefetch works;
- artwork URL extraction works;
- duplicate skip works;
- session route blacklist/fallback logic works;
- long session download fails when all current routes become unusable.

## Current Architecture Diagram

```text
User URL / Playlist
        |
        v
SoundCloudProvider.fetchPlaylistEntries()
        |
        |-- gateway playlist attempt
        |
        |-- yt-dlp --flat-playlist --dump-single-json
        |
        v
Flat playlist queue
        |
        v
PlaylistDownloadOrchestrator
        |
        |-- duplicate check before network
        |
        |-- bounded metadata prefetch
        |       |
        |       v
        |   SoundCloudProvider.fetchMetadata()
        |       |
        |       v
        |   YtDlpRuntimeManager.getInfo()
        |
        |-- current track metadataFor()
        |
        |-- SoundCloudProvider.downloadTrack()
        |       |
        |       v
        |   YtDlpRuntimeManager.execute()
        |
        |-- StorageManager.saveAudioFile()
        |
        |-- LibraryRepository.rememberSavedAudioAsync()
        |
        v
Room-backed Library
```

## Part 1 - Metadata vs Audio Separation

Status: partially separated.

Metadata stage exists:

- `SoundCloudProvider.fetchMetadata(...)`
- `SoundCloudProvider.fetchMetadataInternal(...)`
- `PlaylistDownloadOrchestrator.fetchPrefetchMetadata(...)`
- `PlaylistDownloadOrchestrator.metadataFor(...)`

Metadata contains:

- title;
- artist/uploader;
- duration;
- thumbnail URL;
- source URL / webpage URL;
- format list.

Download stage exists:

- `SoundCloudProvider.downloadTrack(...)`
- `SoundCloudDownloadEngine.executeDownload(...)`

Download uses prepared `SoundCloudMetadata`.

Important behavior:

- playlist queue starts from flat entries;
- flat entries are placeholders, not final metadata;
- prefetch fills real metadata in the background;
- `metadataFor()` first checks `metadataCache`;
- if metadata is cached, download does not resolve metadata again;
- if metadata is not cached or prefetch timed out, the current track resolves metadata on demand.

Answer: metadata is not intentionally resolved repeatedly for every track if prefetch succeeds. Repeated metadata happens only when cache is missing, prefetch fails, or route failure prevents prefetch completion.

## Part 2 - yt-dlp Runtime Bottleneck

Status: real bottleneck risk confirmed by code.

`YtDlpRuntimeManager` wraps all yt-dlp access behind:

```text
executionGate = Mutex()
```

Both paths use the same gate:

- `getInfo(...)` for metadata;
- `execute(...)` for playlist resolve, route benchmark, and audio download.

Implication:

Metadata prefetch launches coroutines and has bounded concurrency via:

```text
prefetchSemaphore = Semaphore(2)
```

But actual yt-dlp execution is serialized by `executionGate`.

So prefetch can improve orchestration and cache readiness, but it is not true parallel yt-dlp execution. It mainly prevents waiting for metadata at the exact moment the next track starts when the runtime has had time to process it earlier.

This matters for long playlists:

- if audio download holds the yt-dlp gate for a long time, metadata prefetch may wait;
- if route failures cause timeouts, serialized metadata failures can block useful work;
- increasing prefetch concurrency above 2 would not solve this and can worsen pressure.

## Part 3 - Route Validation Gap

Status: main blocker.

Current route architecture has:

- route profiles;
- route status;
- fallback;
- score;
- benchmark;
- session failed route memory in playlist orchestration.

But the 500-track failure shows route usability is still not proven strongly enough before or during long download sessions.

Observed validation result from the existing report:

```text
SC_PLAYLIST_FLAT_RESULT title="Chill/PHONK" entries=500
SC_PLAYLIST_METADATA_PREFETCH_DONE track=2 durationMs=11845 title="JUNGLE   [600 FOLLOWERS]" artist="erickD" artwork=true
SC_SESSION_ROUTES_EXHAUSTED failed=BYEDPI_SC_01,BYEDPI_SC_02,BYEDPI_SC_03,BYEDPI_SC_04,TPWS_SC_01
PLAYLIST_DOWNLOAD_COMPLETE savedTracks=2 failedTracks=498
```

The two saved tracks were duplicate skips, not confirmed new audio downloads.

Diagnosis:

```text
proxy started
    !=
SoundCloud route usable
```

A route needs separate real-operation validation:

```text
Proxy start
    +
SoundCloud metadata success
    +
Audio first byte success
    =
route usable
```

Required operation-specific logs:

```text
METADATA_ROUTE_SUCCESS
METADATA_ROUTE_FAIL

AUDIO_ROUTE_SUCCESS
AUDIO_ROUTE_FAIL
```

The current logs already have route-level metadata/download signals in places, but the route profile promotion/health model should not treat process startup as enough proof.

## Where Time Is Spent

Current exact timings are partially available, not complete.

Known from code/report:

- playlist resolve produced 500 entries successfully;
- first confirmed metadata prefetch for track 2 took `11845ms`;
- prefetch timeout is `12000ms`;
- current-track metadata timeout is `20000ms`;
- full playlist ended with `savedTracks=2 failedTracks=498` after route exhaustion.

Missing measurements:

- total playlist resolve duration;
- first download start time;
- per-track audio first byte;
- per-track audio download duration;
- metadata cache hit ratio across the full session;
- artwork download duration and cache-hit ratio for new tracks.

## What Fails During 500-Track Playlist

The failure is not queue creation.

The failure is:

```text
routes become unusable
    |
    v
metadata/audio operations cannot continue
    |
    v
session route set exhausted
    |
    v
remaining non-duplicate tracks fail
```

This is why the result was:

```text
savedTracks=2
failedTracks=498
```

## Recommendation

### A. Keep current yt-dlp pipeline

Recommended now.

Reasons:

- yt-dlp already extracts SoundCloud playlist metadata, artwork, formats, and stream data;
- current app already uses `youtubedl-android`, not raw `ProcessBuilder`;
- playlist flat queue and metadata prefetch are functioning;
- replacing yt-dlp now risks destabilizing working downloader behavior.

### B. Do not modify metadata layer yet

Not recommended as the next step.

Reason:

The current failure pattern points to route exhaustion, not missing metadata capability.

A lightweight SoundCloud metadata layer may become useful later if measurements prove yt-dlp metadata overhead dominates after network routes are stable.

### C. Optimize network routes next

Recommended smallest change.

Implement route health validation, not new strategies:

1. Start proxy.
2. Run SoundCloud metadata probe through that route.
3. Run short audio first-byte probe through that route.
4. Only then mark route usable/active.
5. Record metadata and audio failures separately.
6. During a playlist session, do not repeatedly use routes that already failed real SoundCloud operations.

## Definition Of Done For Next Pass

500-track playlist should show:

- flat queue appears quickly;
- metadata appears progressively;
- artwork loads or caches progressively;
- duplicates are skipped before network;
- new tracks continue downloading after duplicate skips;
- route failure switches to another route;
- route selection does not rely only on proxy startup;
- no run continues through hundreds of predictable route-exhausted failures.

## Minimal Next Code Change

Add route health validation inside `NetworkRouteManager`, reusing existing yt-dlp request helpers:

```text
activate route
    |
    v
start proxy
    |
    v
metadata probe
    |
    v
audio first-byte probe
    |
    v
return ActiveRoute only if probes pass
```

Do not touch:

- playlist resolver;
- flat queue model;
- metadata prefetch architecture;
- downloader save path;
- player/library UI.

