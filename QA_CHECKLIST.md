# QA_CHECKLIST

## LIBRARY TESTS

[ ] Open empty library
[ ] Open library with 100 tracks
[ ] Open library with 1000 tracks
[ ] Scroll smoothly
[x] Switch tabs (Tracks / Playlists / Artists on API 36 QA emulator)
[x] Restart app (debug upgrade / cold launch retains the QA library)
[ ] Add one track
[ ] Remove one track
[ ] Cache/artwork remains correct

## DOWNLOAD TESTS

[ ] Valid track URL
[ ] Invalid URL
[ ] on.soundcloud.com URL
[x] Playlist URL preview creates a flat queue without auto-download
[x] Explicit playlist Download button is visible before the track preview list
[ ] Private track
[ ] Deleted track
[ ] No internet
[ ] Timeout
[ ] Cancel download
[ ] Retry

## STORAGE TESTS

[x] File visible in Music/SaunDo
[x] File survives app restart (QA-Upgrade.wav)
[x] Library survives restart (existing QA track / favorites / playlist)
[ ] Delete track removes file
[ ] Missing file handled correctly

## PLAYER TESTS

[x] Library track click starts the internal Media3 player
[x] Mini player appears from PlayerRepository state
[x] Fullscreen player opens from internal playback state
[x] Media notification receives title/artist
[ ] Artwork visible in mini/fullscreen player
[x] Play
[x] Pause
[x] Next
[x] Previous
[x] Seek
[ ] Background playback
[x] Long title (controls remain reachable at 320 × 480 dp, font scale 1.5)
[ ] Shuffle
[ ] Repeat

## PRODUCT UI REGRESSIONS — 2026-10-15

[x] Mini player stays above bottom navigation / system gesture area
[x] Library selection actions remain above the mini player
[x] Artist detail selection actions remain above the mini player
[x] Bulk delete opens a confirmation; Cancel keeps the selected file readable
[x] Queue with 30 items keeps Clear / Close visible without scrolling to its end
[x] RU/EN picker changes actual Android string resources
[x] Selected language survives activity recreation
[x] Storage cleanup confirmation opens and Cancel preserves music
[x] Settings controls remain readable/reachable at system font scale 1.5
[x] Track metadata changes keep player control positions stable

Automated final run: 79 JVM tests and 5 selected UI tests passed on API 36. This is a targeted regression pass, not a complete release audit.

See `docs/PRODUCT_QUALITY_2026_10_15.md` for the verification environment and limits. Unchecked release/network/large-library scenarios remain open.

## TEXT INPUT TESTS

[ ] Copy
[ ] Cut
[ ] Paste
[ ] Select all
[ ] Long URL paste
[ ] Keyboard search

## NETWORK ROUTE TESTS

[x] First app launch works without route benchmark
[x] Playlist queue creation is not blocked by route benchmark
[~] First download selects a route immediately
[ ] Manual route benchmark works
[ ] Benchmark downloads only a small sample, not a full track
[ ] Best reliable route saved after restart
[ ] Route profile survives app restart
[x] Failed route switches to backup during metadata/download
[~] Prefetch uses session/fallback route instead of returning to failed default route
[x] Playlist flat resolve tries backup routes after a failed fallback
[ ] Unreliable fast route is not promoted below reliability threshold
[ ] Outdated profile warning appears
[ ] Rebenchmark updates ranking
[ ] Download works after route change
[ ] No full benchmark before every download
[ ] Logs do not contain proxy credentials or sensitive route data

## ARTWORK TESTS

[x] Metadata contains thumbnail URL for tested track
[~] Artwork downloader tries resized SoundCloud image variants
[ ] `ARTWORK_DOWNLOAD_SUCCESS`
[ ] `LIBRARY_ARTWORK_READY`
[ ] `LIBRARY_TRACK_UPSERT artworkLocal=true`
[ ] Existing rows with `artworkLocal=false` can be repaired without audio redownload
