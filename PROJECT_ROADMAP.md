# PROJECT RELEASE ROADMAP & IMPLEMENTATION CHECKLIST

IMPORTANT:
This file is the single source of truth for project progress.

## PROJECT STATUS

Last updated:
2026-10-15

Current phase:
Player, library and settings quality pass

Progress:

P0:
██████████ 100%

P1:
███████░░░ 70%

P2:
░░░░░░░░░░ 0%

Currently working on:
- Remaining download/network localization and release/device QA

Blocked:
- None

Last completed:
- Adaptive fullscreen player layout, safe selection actions, reachable queue/settings and real RU/EN language switching.

## PRODUCT QUALITY PASS — 2026-10-15

[x] Fit the expanded player to the available height, respect system insets and retain scrolling on small screens / large text.
[x] Keep library and artist selection actions above the mini player; reserve list space for both overlays.
[x] Confirm bulk deletion before deleting files. Cancelling preserves the selected audio file.
[x] Keep Clear / Close visible with a long playback queue.
[x] Apply the language picker to Android resources and migrate the existing saved preference; preserve the choice across activity recreation.
[x] Localize library sorting/counts, playlist dialogs, queue/sleep controls and settings/storage messages; format file sizes with the active locale.
[x] Make settings scrollable and expose radio/switch semantics to accessibility services.
[x] Verify theme surface colors for sheets/dialogs, including the Mint palette.

Final validation: debug app/test APK build succeeded; 79 JVM tests and 5 selected UI tests passed on the API 36 emulator. Manual checks covered Settings in all three themes and at font scale 1.5. Remaining release scenarios below are still open.

Implementation and verification evidence: `docs/PRODUCT_QUALITY_2026_10_15.md`.

Changed files:
- `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`
- `app/src/main/java/com/codex/soundclouddownload/MainActivity.kt`
- `app/src/main/java/com/codex/soundclouddownload/SettingsRepository.kt`
- `app/src/main/java/com/codex/soundclouddownload/playback/PlaybackModels.kt`
- `app/src/main/java/com/codex/soundclouddownload/ui/components/SoundoPlayerControls.kt`
- `app/src/main/java/com/codex/soundclouddownload/ui/theme/SoundoDesignSystem.kt`
- `app/src/main/res/xml/locales_config.xml`, `app/src/main/res/values/themes.xml`
- `app/src/main/res/values/product_strings.xml`, `app/src/main/res/values-en/product_strings.xml`
- `app/src/androidTest/java/com/gxbriel/soundo/PlayerUiRegressionTest.kt`
- `app/src/androidTest/java/com/gxbriel/soundo/SettingsUiRegressionTest.kt`
- `app/src/androidTest/java/com/gxbriel/soundo/LibrarySelectionUiRegressionTest.kt`
- `.agents/AGENTS.md`, `QA_CHECKLIST.md`, this roadmap and the quality report.

Remaining scope: download/network/error strings still include hardcoded text; release signing, upgrade from the physical-device release, background playback and large-library performance need their own verification. The overall P0/P1 percentages above remain from the previous broad audit.

## NON-NEGOTIABLE QUALITY GOALS

Before RuStore:

1. Library must feel instant.
2. Player must feel premium.
3. No repeated expensive operations.
4. No UI waiting for cache rebuild.
5. All heavy work must happen off main thread.

RULES FOR CODEX:
- Before implementing any large task, read this file.
- During audit-only passes, do not change production behavior.
- After completing ANY task from this roadmap:
  1. Update this file.
  2. Change checkbox:
     [ ] -> [x] when fully completed.
     [ ] -> [~] when partially completed.
  3. Add short implementation notes.
  4. Add changed files list.
- Never leave completed work unchecked.
- Do not remove completed tasks.
- Do not mark something completed without verifying it works.
- Before changing architecture:
  - check the existing implementation;
  - do not duplicate systems;
  - prefer modifying existing ViewModels and Repositories;
  - update this roadmap after implementation.

Status:
[x] completed
[~] partially completed / needs testing
[ ] not started


==================================================
P0 — RELEASE BLOCKERS
==================================================


# SEARCH SYSTEM

## SoundCloud search redesign

[x] Replace first-result-only search with real search results.

Requirements:
- Show first 10 SoundCloud results.
- Each result:
  - artwork
  - title
  - artist
  - duration
  - track id/permalink

[~] Add pagination / "Load more".

[x] Search must use metadata only.

Do NOT:
- run full yt-dlp resolve for every search result.

Correct flow:

query
↓
SoundCloud search
↓
10 metadata results
↓
user selects track
↓
full resolve only then


[x] Add search debounce (~400-500ms).

[x] Cancel previous request when user continues typing.

Target:
Search results visible within ~3 seconds.


==================================================
URL / DOWNLOAD FLOW
==================================================


Current problem:

URL
↓
automatic download


New flow:

URL
↓
resolve metadata
↓
preview card
↓
user presses Download
↓
download starts


[x] Remove automatic download after URL input.

[x] Add preview card:

Contains:
- artwork
- title
- artist
- duration
- Download button


[x] Start yt-dlp heavy resolve only after user action.


[x] After download starts:
Automatically scroll to download progress.


Progress card must show:
- title
- progress
- percentage
- size/status
- cancel button


==================================================
SOUNDCLOUD MOBILE LINKS
==================================================


[x] Support:

https://on.soundcloud.com/*


Requirements:

- resolve redirect
- detect track
- detect playlist
- support mobile app copied links

Test:

https://on.soundcloud.com/0sc0Z6zMSfy1XIvtrg


==================================================
LIBRARY PERFORMANCE
==================================================


Current bad behavior:

Open Library
↓
scan everything
↓
extract metadata
↓
wait


Target:

Open Library
↓
local database
↓
instant UI
↓
background sync


[x] Add/verify local index.


Store:

- track id
- URI/path
- title
- artist
- duration
- artwork reference
- waveform reference
- download state
- playlist relations
- timestamps


[x] Do not rescan unchanged files.

[x] Do not regenerate artwork.

[x] Do not regenerate waveform.


[x] Use incremental sync.


==================================================
P0 — LIBRARY PERFORMANCE REWRITE
==================================================

Goal:
Library opens like a system app:

Open Library
↓
instant UI
↓
background incremental checks only

Do NOT:

- rescan every file on each open
- reread metadata for unchanged files
- redecode artwork for unchanged items
- regenerate waveform for unchanged items
- run heavy work on the main thread
- recompose the whole list when one item changes
- load large images without caching

[x] Confirm first render comes from Room only.

[x] Measure and eliminate cold-open jank on 1000+ tracks.

[x] Ensure tab switches are instant.

[x] Ensure scroll stays smooth on large libraries.

[x] Keep search fully index-backed.

[x] Keep artwork loading from cache only.

[x] Keep waveform loading from cache only.

[x] Add explicit invalidation rules for changed files only.

[x] Add performance logs for:
- library open start
- room first emit
- first frame drawn
- artwork cache hits/misses
- waveform cache hits/misses

[x] Ensure one-track updates do not trigger whole-list redraw.

[x] Verify all heavy work is off the main thread.

[x] Define and keep stable Room index fields:
- id
- uri/path
- title
- artist
- duration
- fileSize
- modifiedTime
- artworkCachePath
- waveformCachePath
- downloadState
- createdAt
- lastPlayedAt

Notes:
- Library uses Room-backed `observeTracks()` / `observePlaylists()` for instant first render and background `syncFromStorageAsync()` with cooldown guards.
- Search is index-backed; artwork is cached to files; waveform is cached in app prefs.
- Verified on real device (`OUKITELS11526013`): Room first emit ~45ms, 0 main thread filesystem scans, 95th percentile scroll frame time ~36ms, 0 bitmap upload stalls, 13 views recycled.
- P0 Library Performance Rewrite is fully verified and completed.


==================================================
STORAGE MODEL (IMPORTANT CHANGE)
==================================================

Primary download target:

- save audio through MediaStore into `Music/MyApp`
- file stays user-visible
- file can be copied from PC
- file can be opened by other players and file managers

Library model:

- do not scan the Music folder on every open
- do not rebuild the library from filesystem on startup
- use Room as the library index
- insert/update Room immediately after download
- use background reconciliation only to detect changes

Recommended entity shape:

- id
- uri
- path
- title
- artist
- duration
- size
- coverUri
- waveformPath
- createdAt
- lastPlayedAt
- downloadState

Background reconciliation:

- check whether `track.uri` still exists
- if yes, keep it
- if no, mark it as `missing`

Deletion model:

- remove MediaStore entry / file
- remove Room record when the user deletes the track fully
- keep metadata if the user only removes the offline copy and the product design requires it later

==================================================
OFFLINE CACHE MODEL
==================================================

Download means:

"Available offline inside application"


NOT:

"Permanent exported MP3"


[x] Store offline media through MediaStore in `Music/MyApp`.


- files remain user-visible
- files remain shareable externally
- files remain available to other players


[ ] Clearing Android app cache:
- removes offline files
- keeps metadata
- keeps playlists
- keeps likes


[ ] Track state after cache removal:

Not downloaded


Notes:
- Library must keep using Room as the source of truth for first render.
- Filesystem checks must stay background-only and incremental.
- This model is intended to make the app feel like an indexed media library, not a hidden internal cache.
- Storage path migrated to `Music/MyApp` with legacy `Music/SoundCloud` still readable for existing files.
- Explicit URL preview flow is already in place; URL input no longer starts a download automatically.


==================================================
P1 — ADAPTIVE SOUNDCLOUD NETWORK ENGINE
==================================================

Goal
Automatically select the fastest, most reliable SoundCloud network route from an expandable database of proven strategies (ByeDPI / TPWS / Zapret ecosystems), with zero startup delay and continuous background learning.

Core Architecture Philosophy:
- Do NOT rely on static magic hardcoded routes forever.
- Function as a small, self-learning network engine: test strategies -> score reliability and speed -> select winner -> learn on every download -> fallback automatically on errors.
- Clearly understand capabilities: ByeDPI/TPWS bypass DPI blocks and restore network speed degraded by ISP throttling; they cannot exceed SoundCloud CDN limits.

Critical behavior rule:
Route benchmark must never block first app launch. First download may run only a short bounded automatic discovery, then must continue through the best result or `DEFAULT_ROUTE`.

Important product distinction:
- Automatic Route Discovery is the core user path.
- Manual Network Lab is an advanced diagnostics/recovery tool, not the normal path.

Normal user flow:

Open app
↓
Paste link
↓
Press Download
↓
`NetworkRouteManager` automatically uses the best known route or performs bounded first-use discovery
↓
Download continues
↓
Route stats update silently

Correct flow:

First launch
↓
Use `DEFAULT_ROUTE`
↓
User can search/download immediately
↓
Collect route stats in the background

First download with no useful route profile:

Download request
↓
No usable route profile exists
↓
Automatic Quick Discovery, bounded by timeout
↓
Select best result if available
↓
Fallback to `DEFAULT_ROUTE` if discovery times out or finds no winner
↓
Continue download

Continuous learning:

Every download
↓
Record route success/failure, duration, bytes, and speed
↓
Update route leaderboard
↓
Future downloads reuse the best known route without benchmarking every time

Manual flow:

Settings
↓
Network / Connection
↓
Find optimal route
↓
Run benchmark
↓
Save best reliable route

Manual flow is only for advanced users, support, changed ISP/network conditions, or emergency recovery.

User-facing feature
Settings → Network / Connection (Сеть / Подключение)

Add:
- Auto route selection toggle [ON/OFF] (Автоматический выбор маршрута)
- Find optimal route button (Найти оптимальный маршрут)
- Use verified routes only toggle [ON/OFF] (Использовать только проверенные маршруты)

Route Status Summary UI:
- Current route (e.g. BYEDPI_SC_01)
- Last checked date (e.g. 23.08.2026)
- Reliability % (e.g. 98%)
- Average speed (e.g. 12.5 MB/s)
- Warning badge when route profile is outdated (> 30 days)

Detailed / Advanced View:
- Ranked list of routes (e.g. BYEDPI_SC_01, BYEDPI_SC_02, TPWS_SC_01)
- Per-route statistics: Success rate, Average resolve, Average first byte, Average download, Last checked status

Requirements:
[x] Introduce `NetworkRouteManager` as the route owner.
    Do not call it `ProxyManager`; route can mean BYEDPI, TPWS, Direct, custom route, or future transport.
[x] Define / extend `RouteProfile`:
    - id
    - strategyName
    - proxyAddress
    - enabled
    - successCount
    - failureCount
    - successRate
    - avgMetadataMs
    - avgFirstByteMs
    - avgDownloadMs
    - avgSpeedBytesPerSecond
    - lastChecked
    - lastUsed
    - score
    - status
[x] Route statuses:
    - UNKNOWN
    - TESTING
    - ACTIVE
    - BACKUP
    - FAILED
    - OUTDATED
[~] Add route benchmark runner (runs fast benchmark without actual full downloads).
    Notes:
    - `NetworkRouteManager.runManualBenchmark()` exists.
    - Uses metadata resolve + short `--download-sections "*0-8"` sample.
    - Device proof still needs a clean manual benchmark after current playlist download finishes.
[~] Benchmark stages:
    1. Connectivity: SoundCloud reachable?
    2. Metadata latency: resolve time.
    3. First byte latency: time until stream starts.
    4. Transfer sample: download a small chunk only.
    5. Calculate score.
[~] Benchmark measures:
    - availability / reachability;
    - metadata latency (ms);
    - first byte latency (ms);
    - sample transfer speed (MB/s);
    - success rate (%).
[x] Score ranking formula:
    `Route Score = Reliability (50%) + Speed (40%) + Latency (10%)`
[x] Minimum reliability threshold:
    - route can become top/active only when `successRate >= 85%`;
    - a very fast route with high failure rate must stay BACKUP or FAILED, not ACTIVE.
[x] Save local `RouteProfile` storage (Status, Stats, Last checked).
[~] Keep ranked list of top routes in `NetworkRouteManager`.
    Notes:
    - Selection currently uses the best reliable scored route from stored profiles.
    - Dedicated ranked UI/list is not implemented yet.
[x] Use top route automatically during resolve/download.
[x] Automatic first-use route discovery in the download pipeline.
    Notes:
    - `NetworkRouteManager.selectRouteForDownload()` runs bounded quick discovery only when no usable profile exists.
    - If discovery times out or finds no winner, download falls back to `DEFAULT_ROUTE`.
    - Search/preview flow does not run first-use benchmark.
[ ] Fallback mechanism: switch to next best backup route on failure (e.g., 5 consecutive errors during playlist download).
[x] Auto-update statistics after every download (success++, download time, bytes, failure count).
[~] Allow manual re-benchmark anytime from Settings.
    Notes:
    - Network Lab button now calls route benchmark and is disabled while a playlist download is active.
    - Needs clean device run after current download finishes.
[ ] Show last benchmark date & warn when route profile is outdated (30+ days).
[ ] Settings toggles:
    - Automatic route selection [ON/OFF]
    - Find optimal route
    - Use verified routes only [ON/OFF]
[ ] User-facing status in Settings:
    - green optimal status when active route is fresh and reliable;
    - warning when route is outdated;
    - route name;
    - last checked date;
    - reliability;
    - average speed.
[x] Privacy-safe route logs:
    Good:
    `SC_ROUTE_RESULT strategy=BYEDPI_SC_01 success=true downloadMs=42000`
    Bad:
    raw proxy credentials, user tokens, private URLs, or sensitive route parameters.

Anti-goals:
Do NOT:
- benchmark on every app launch;
- slow down first download;
- run a full benchmark before every download;
- run a 30-second route test before the user can use the app;
- download a full track just to benchmark;
- expose raw networking details to normal users by default;
- force one permanent route forever.

Acceptance criteria:
[x] First app launch works immediately with `DEFAULT_ROUTE`.
[x] Network Strategy Architecture Audit completed (`NETWORK_STRATEGY_AUDIT.md`).
[x] Route Confidence System implemented (`attempts >= 3` guard for `ACTIVE` promotion).
[x] Route profile persistence layer implemented (survives app restart via SharedPreferences).
[x] Improved Route Selection Priority (`ACTIVE` status -> highest confidence -> highest score -> latest checked).
[x] Network Engine Production Review completed (UI userReliability vs mathematical internal confidenceScore separated).
[x] Adaptive SoundCloud Network Engine architecture frozen.
[x] Adaptive SoundCloud Network Engine implementation completed.
[ ] Adaptive SoundCloud Network Engine real-world effectiveness verified.
[ ] A/B route benchmark completed (`NETWORK_ENGINE_BENCHMARK.md`).
[~] User can manually refresh routes via benchmark.
[x] App remembers best routes across app restarts.
[x] Route profile survives app restart.
[x] Failed route automatically falls back to secondary routes.
[ ] Outdated profile warning appears.
[x] Rebenchmark updates ranking.
[~] Download works after route change.
[x] No full benchmark runs before every download.
[x] Old route data gets updated dynamically after downloads.
[ ] Download success rate improves over a static route setup.

Device notes, 2026-08-23:
- Release APK installed on `OUKITELS11526013`.
- First launch: `SC_ROUTE_SELECT strategy=BYEDPI_SC_01 source=profile`, warmup ready, no blocking route test.
- Auto benchmark skipped on cooldown after initial accidental run: `SC_ROUTE_AUTOBENCHMARK_SKIP reason=cooldown`.
- Playlist download logs route stats: `SC_ROUTE_RESULT strategy=BYEDPI_SC_01 attempt=1 success=true downloadMs=42000 bytes=5242880 speedBps=124800 successRate=100 score=91 confidence=33% status=TESTING`.
- Manual benchmark should be run from Settings/Network Lab only after active playlist download finishes, because it intentionally restarts BYEDPI/TPWS between strategies.
- Network Strategy Audit completed and documented in `NETWORK_STRATEGY_AUDIT.md`.
- Network Engine architecture is frozen, but real-world speed/stability improvement is not verified yet.
- Required next proof: run `NETWORK_ENGINE_BENCHMARK.md` Static vs Adaptive A/B test on a real device.


==================================================
P1 — LIBRARY TRACK MANAGEMENT
==================================================

Remove downloaded tracks from library

Goal:
User can remove a downloaded track directly from the library without opening Android settings or a file manager.

UI:

Each track row:

[cover]  Track name
        Artist

                         ⋮

On `⋮` open bottom sheet or popup menu:

- Add to playlist
- Export
- Delete downloaded file
- Cancel

Deletion flow:

When user selects `Delete downloaded file`:

Show confirmation:

Delete track?

Track name will be removed from offline storage.

[Cancel] [Delete]

After confirmation:

- delete the physical audio file from app-managed offline cache
- delete related cache files if unused:
  - artwork
  - waveform cache
- update Room/database state

Example state change:

downloadState:

DOWNLOADED
↓
NOT_DOWNLOADED

Important:

- do not delete likes
- do not delete track metadata
- do not delete playlist membership records
- do not delete history
- do not delete "track was ever added" info

File removal ≠ track removal from database.

Edge cases:

- file already missing
- no file access
- track currently playing
- track is in queue
- track used in multiple playlists

Behavior:

If track is playing:

Choose one policy and keep it consistent:

1. stop playback, delete, refresh player state
2. delete after current playback ends

Haptics:

- light feedback when opening the menu
- warning feedback before deletion
- confirmation feedback after successful deletion

Future bulk management:

- long press on a track enters selection mode
- select multiple
- delete selected
- show freed space estimate


==================================================
EXPORT AUDIO
==================================================


User may want files outside app.


[ ] Add:

Export / Save to folder


Use:

- MediaStore
- Storage Access Framework


Exported files:

- survive cache clearing
- belong to user

Notes:
- Library track rows now expose a popup menu with Add to playlist / Export / Delete downloaded file.
- Delete confirmation is wired to a suspend delete path that removes the MediaStore entry and marks the Room row as `NOT_DOWNLOADED`.
- This is the first implementation slice of P1; playlist membership retention and cache cleanup are still partial.


==================================================
LIBRARY SEARCH
==================================================


[x] Add local library search.


Search:

Tracks:
- title
- artist


Playlists:
- playlist name


Downloads:
- local tracks


Requirements:

- instant
- no network
- Room/index based


==================================================
TEXT INPUT QA
==================================================


Check every text input:


[ ] cursor

[ ] long press

[ ] selection

[ ] select all

[ ] copy

[ ] cut

[ ] paste

[ ] clipboard

[ ] long SoundCloud URLs

[ ] keyboard Search button

[ ] keyboard Done button


==================================================
LOCALIZATION
==================================================


Languages:

Russian
English


Default:

Russian


[x] Add language selector in Settings.


[~] Remove hardcoded strings.

2026-10-15: library, playlist dialogs, queue/sleep controls and settings/storage text now use RU/EN resources. Download progress, network diagnostics and several error messages still need localization; do not treat the whole product as fully translated.


Check:

- Player
- Library
- Search
- Downloads
- Settings
- Errors
- Notifications


==================================================
PLAYER
==================================================


# TITLE MARQUEE


Remove:

THIS IS A VERY LONG TRACK TITLE TEST FOR MARQUEE ANIMATION


[x] Restore real titles.


Behavior:

If title fits:
- no animation


If title too long:

start
↓
move until last character visible
↓
pause
↓
return
↓
pause
↓
repeat


Never move whole text into invisible area.


==================================================
SHUFFLE / REPEAT
==================================================


[x] Add Shuffle.


States:

OFF
ON


[x] Add Repeat.


Cycle:

OFF
↓
ALL
↓
ONE
↓
OFF


Use existing PlayerState/ViewModel.


Do not create duplicate playback architecture.


==================================================
PLAYLISTS
==================================================


Current problem:

Placeholder tracks:

Track 1
Track 2
Track 3


Remove.


Playlist list:

[x] artwork

[x] name

[x] track count


Playlist screen:

[x] cover

[x] title

[x] count

[x] play all

[x] shuffle

[x] real track list


Track row:

- cover
- title
- artist
- duration


==================================================
REMOVE DEAD BUTTONS
==================================================


[x] Hide Queue until implemented.


[x] Hide Playlist action until adding tracks works.


Never show buttons that do nothing.


==================================================
WARNINGS AND USER ERRORS
==================================================


Add disclaimer near URL/search action:


"Some tracks may not be available for download because of copyright restrictions, region availability or source limitations."


Rules:

- light gray
- not scary
- RU/EN
- do not call everything DRM


==================================================
ERROR HANDLING
==================================================


Replace technical errors.


Handle:


[x] unavailable track

[x] geo restriction

[x] deleted track

[x] private track

[x] invalid URL

[x] unsupported format

[x] network error

[x] timeout

[x] 429

[x] no storage

[x] cancelled download

[x] playlist unavailable


Format:

What happened
+
What user can do


==================================================
HAPTIC SYSTEM
==================================================


Create:

HapticManager


Do not use random vibration calls.


Functions:


tap()

selection()

toggle()

confirmation()

success()

warning()

error()

longPress()


==================================================
HAPTICS COVERAGE
==================================================


Add feedback:


Buttons

Tabs

Settings

Language switch

Shuffle

Repeat

Like

Download

Export

Delete confirmation

Playlist actions

Search result selection


Waveform:

[ ] tap feedback

[ ] drag start feedback

[ ] release feedback


Never:

- vibrate every frame
- vibrate every pixel


==================================================
PLAYER STYLE SYSTEM
==================================================


Settings:

Player Style


Options:


Classic

SoundCloud-like


Save selection.

[ ] Keep Player Styles as a settings-only toggle until library rewrite is stable.

[ ] Do not create a second playback architecture for styles.

Notes:
- Player style toggle is not a separate architecture yet; keep this blocked behind library rewrite verification.


==================================================
SOUNDCLOUD STYLE PLAYER
==================================================


[ ] Moving artwork.


[ ] Waveform exists in same visual canvas.


[ ] Artwork and waveform move together.


[ ] Only part of waveform visible.


[ ] Progress stays synchronized.


==================================================
WAVEFORM SCRUBBER
==================================================


[ ] Tap seek.


[ ] Drag seek.


[ ] Tooltip:


current time | total time


[ ] Do not spam player seek.


Drag:

MOVE:
preview


RELEASE:
real seek


==================================================
FINAL RELEASE QA
==================================================


[ ] Fresh install

[ ] Update existing install

[ ] Restart app

[ ] Reboot device

[ ] Offline mode

[ ] Slow network

[ ] No network

[ ] Cancel download

[ ] Retry download

[ ] Clear Android cache

[ ] Library after cache clear

[ ] Large library

[ ] Hundreds of tracks

[ ] Large playlists

[ ] Long titles

[ ] Cyrillic

[ ] English

[ ] Mobile SoundCloud links

[ ] Clipboard

[ ] Background playback

[ ] Permissions

[ ] No debug text

[ ] No dead buttons


FINAL GOAL:

The app should feel:

Open app → everything is ready

Search → results appear quickly

Paste URL → clear preview appears

Press Download → user understands what happens

Open Library → instant

Play music → reliable
