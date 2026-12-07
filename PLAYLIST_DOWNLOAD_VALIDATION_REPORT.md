# Playlist Download Validation Report

Last updated: 2026-08-23

## Scope

Device validation for the full playlist pipeline without changing code during the test.

Playlist:
https://soundcloud.com/kiozome/sets/chill-phonk

Target:
Verify playlist resolve, metadata prefetch, route switching, duplicate skip, download queue, file save, Room update, artwork, and final completion behavior for a 500 track playlist.

## Result

Status: FAIL

The pipeline does not pass full 500-track download validation yet.

Final observed result:

```text
PLAYLIST_DOWNLOAD_COMPLETE savedTracks=2 failedTracks=498
```

The two saved tracks were already existing local duplicates. No new successful audio file save was confirmed during this validation pass.

## Pass

- [x] Playlist URL resolves as a flat queue.
- [x] Queue size is 500.
- [x] Metadata prefetch starts.
- [x] At least one prefetched track receives real title, artist, and artwork.
- [x] Artwork loads into UI through image loading path.
- [x] Duplicate skip runs before network download.
- [x] Duplicate skip works by source URL.
- [x] Session route blacklist is active.
- [x] Failed session routes are blocked from repeated selection.
- [x] Exhausted route state is detected.

## Fail

- [ ] Full 500-track playlist download completes successfully.
- [ ] New tracks are downloaded after duplicate skip.
- [ ] New audio files are saved to MediaStore during this run.
- [ ] New Room track upserts are confirmed during this run.
- [ ] New local artwork cache is confirmed during this run.
- [ ] Average time between tracks is acceptable.

## Evidence

Live preview/resolve evidence observed during the validation run:

```text
SC_PLAYLIST_FLAT_RESULT title="Chill/PHONK" entries=500
SC_PLAYLIST_QUEUE_CREATED playlistName="Chill/PHONK" size=500 route=BYEDPI_SC_01
SC_PLAYLIST_METADATA_PREFETCH_DONE track=2 durationMs=11845 title="JUNGLE   [600 FOLLOWERS]" artist="erickD" artwork=true
ASYNC_IMAGE_SUCCESS_COUNT total=1 url="https://i1.sndcdn.com/artworks-000357867840-rlx6zm-original.jpg"
SC_SESSION_ROUTE_FAIL strategy=BYEDPI_SC_01
SC_SESSION_ROUTE_SWITCH from=BYEDPI_SC_01 to=BYEDPI_SC_02 operation=PREFETCH_METADATA excluded=BYEDPI_SC_01
SC_SESSION_ROUTE_FAIL strategy=BYEDPI_SC_02
SC_SESSION_ROUTE_BLOCKED strategy=BYEDPI_SC_02 reason=session_failed
SC_SESSION_ROUTE_SWITCH from=BYEDPI_SC_02 to=BYEDPI_SC_03 operation=SESSION_ROUTE_SELECT excluded=BYEDPI_SC_01,BYEDPI_SC_02
```

Final download evidence still present in logcat after completion:

```text
PLAYLIST_DOWNLOAD_START playlistName="Chill/PHONK" playlistSize=500
PLAYLIST_TRACK_SKIPPED_DUPLICATE position=1 title="driver - flexin (2).m4a" source=url
PLAYLIST_TRACK_SKIPPED_DUPLICATE position=2 title="erickD - JUNGLE   [600 FOLLOWERS] (1).m4a" source=url
SC_SESSION_ROUTE_FAIL strategy=BYEDPI_SC_04
SC_SESSION_ROUTE_SWITCH from=BYEDPI_SC_04 to=TPWS_SC_01 operation=SESSION_ROUTE_SELECT excluded=BYEDPI_SC_01,BYEDPI_SC_02,BYEDPI_SC_03,BYEDPI_SC_04
SC_SESSION_ROUTE_FAIL strategy=TPWS_SC_01
SC_SESSION_ROUTES_EXHAUSTED failed=BYEDPI_SC_01,BYEDPI_SC_02,BYEDPI_SC_03,BYEDPI_SC_04,TPWS_SC_01
PLAYLIST_DOWNLOAD_COMPLETE savedTracks=2 failedTracks=498
```

## Timing

- Playlist resolve to flat queue: confirmed, but exact start timestamp was not retained in the final log buffer.
- First confirmed metadata: track 2 in 11845 ms.
- Download start: 21:56:31.528.
- Route exhaustion detected: 21:56:53.254.
- Download completion: 21:57:28.360.

## Diagnosis

The playlist orchestration layer is functioning:

- It creates the 500 item queue.
- It starts metadata prefetch.
- It reuses duplicate checks before download.
- It switches routes and respects the session blacklist.

The full validation fails because all currently available production routes in this session were exhausted:

```text
BYEDPI_SC_01
BYEDPI_SC_02
BYEDPI_SC_03
BYEDPI_SC_04
TPWS_SC_01
```

After route exhaustion, the remaining non-duplicate tracks cannot resolve metadata and therefore cannot start audio download.

## Release Readiness

Current verdict:

Not ready to mark full playlist download as release-ready.

Reason:
The app can resolve and orchestrate the playlist, but it cannot complete a large playlist download on the current device/network route set.

## Next Investigation Target

Do not redesign playlist orchestration first.

Next target should be network route effectiveness:

- Verify whether proxy engines are actually listening and accepting connections after route activation.
- Confirm each route can perform a small SoundCloud metadata request independently.
- Add a bounded route health probe before marking a route usable for playlist metadata.
- Consider adding direct fallback only if SoundCloud is reachable without proxy.
- Avoid continuing through hundreds of tracks after `SC_SESSION_ROUTES_EXHAUSTED`; fail the playlist early with a clear user-facing message.

