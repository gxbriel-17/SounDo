# Restore Analysis: Playlist Download Architecture

Last updated: 2026-08-23

## Problem

Current regression is not the flat playlist extractor itself.

`SC_PLAYLIST_FLAT_RESULT entries=500` means the queue builder works. The broken part is the missing orchestration layer between:

- flat queue placeholders;
- background metadata prefetch;
- actual track download;
- route statistics;
- Room library update.

The UI must not treat `Track 1`, `Track 2`, etc. as final metadata.

## Components That Still Exist

- `SoundCloudProvider.fetchPlaylistEntries(...)`
  - Builds a flat playlist queue.
  - Uses `--flat-playlist --dump-single-json`.
  - Can return placeholder titles.

- `SoundCloudProvider.fetchMetadata(...)`
  - Resolves real title, artist, thumbnail, duration, formats.

- `SoundCloudDownloadEngine.executeDownload(...)`
  - Performs actual track download.

- `NetworkRouteManager`
  - Selects/activates active route.
  - Stores route profile statistics.
  - Records download result.

- `LibraryRepository`
  - Stores downloaded tracks/playlists in Room.
  - Keeps Library UI Room-backed.

## Broken Connection

The current simplified flow had playlist logic inside `MainActivity`:

```text
Playlist URL
  -> flat queue
  -> UI loop
  -> resolve current track metadata
  -> download
```

This reintroduced waiting between tracks and allowed placeholder queue labels to appear as real track data.

## Architecture Contract To Restore

```text
User input
  -> Playlist resolver
  -> Fast flat TrackQueue
  -> DownloadOrchestrator
  -> current track download starts
  -> background metadata prefetch for upcoming tracks
  -> prepared metadata cache
  -> next track uses prepared metadata
  -> downloader
  -> MediaStore
  -> Room
  -> Library
```

`NetworkRouteManager` must be used at track download start, not before playlist queue creation.

## Minimal Fix Plan

1. Keep `fetchPlaylistEntries(...)` as the flat queue builder.
2. Add/restore a dedicated `PlaylistDownloadOrchestrator`.
3. Move playlist metadata prefetch out of `MainActivity`.
4. Keep placeholders as queue state only.
5. UI shows metadata loading until `READY_METADATA`.
6. At each track download start:
   - activate/select route;
   - use prepared metadata if available;
   - otherwise resolve only that one track;
   - download;
   - record route result;
   - update Room.
7. Verify logs:
   - `SC_PLAYLIST_METADATA_PREFETCH_START`
   - `SC_PLAYLIST_METADATA_PREFETCH_DONE`
   - `SC_PLAYLIST_METADATA_PREFETCH_USE`
   - `SC_ROUTE_ACTIVATE`
   - `SC_ROUTE_RESULT`

## Do Not Do

- Do not rewrite the flat extractor because it returns placeholders.
- Do not benchmark routes before queue creation.
- Do not put playlist resolving/downloading/routing back into `MainActivity`.
- Do not store placeholder titles as final metadata.
- Do not create a second downloader, second player, or second library storage system.
