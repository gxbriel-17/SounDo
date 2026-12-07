# Network Engine Benchmark

Last updated: 2026-08-23

## Status

Adaptive SoundCloud Network Engine:

- Architecture: [x] Completed
- Implementation: [x] Completed
- Real-world effectiveness: [ ] Not verified
- A/B benchmark: [ ] Required

Do not mark the engine complete until real device results show that adaptive routing is equal or better than the static baseline.

## Goal

Verify that adaptive route selection improves real SoundCloud download behavior compared with the static `BYEDPI_SC_01` route.

Expected wins are practical, not magical:

- fewer failures;
- fewer timeouts;
- lower first-byte latency;
- better average speed;
- fewer manual retries;
- persistent reuse of a proven route after app restart.

## Scope

Do not change architecture during this benchmark.

Do not add new strategies during this benchmark.

Only measure and compare:

- Static baseline route;
- Adaptive quick scan route;
- Adaptive deep scan route when quick scan is not enough.

Product model:

- Automatic Route Discovery is part of the normal download pipeline.
- Manual Network Lab is only advanced diagnostics/recovery.
- First app launch must not wait for benchmark.
- First download may run a short bounded discovery only when no usable route profile exists.
- Later downloads should reuse the saved leaderboard without benchmarking every track.

## Test Device

Fill during benchmark:

- Device:
- Android version:
- Network:
- Build type:
- APK version:
- App package:
- Date/time:

## Dataset

Use the same tracks for every run.

Recommended:

- 10 individual downloads for a quick A/B check;
- 50 playlist entries for stability and retry behavior.

Playlist candidate:

- `https://soundcloud.com/kiozome/sets/chill-phonk`

Do not use already-downloaded skipped tracks for speed comparison. Skipped tracks prove duplicate performance, not network route performance.

## Metrics

Collect from logs:

- selected strategy;
- metadata resolve time;
- first-byte latency;
- download duration;
- bytes downloaded;
- average speed;
- failures;
- retries;
- fallback route, if any.

Relevant log tags:

- `SC_ROUTE_SELECT`
- `SC_ROUTE_BENCHMARK_START`
- `SC_ROUTE_BENCHMARK_RESULT`
- `SC_ROUTE_BENCHMARK_WINNER`
- `SC_DOWNLOAD_START`
- `SC_ROUTE_RESULT`
- `SC_ROUTE_FALLBACK`
- `SC_DOWNLOAD_ERROR`

## Test A: Static Baseline

Route:

- `BYEDPI_SC_01`

Goal:

Measure old/static behavior before adaptive route selection changes the active route.

Procedure:

1. Ensure active route is `BYEDPI_SC_01`.
2. Download the test dataset.
3. Collect route stats from `SC_ROUTE_RESULT`.
4. Record failures and retries.

Results:

| Track | Strategy | Metadata ms | First byte ms | Download ms | Bytes | Speed B/s | Result | Notes |
| --- | --- | ---: | ---: | ---: | ---: | ---: | --- | --- |
| 1 | BYEDPI_SC_01 |  |  |  |  |  |  |  |
| 2 | BYEDPI_SC_01 |  |  |  |  |  |  |  |

Summary:

- Successful:
- Failed:
- Average download ms:
- Average speed B/s:
- Median first byte ms:
- Notes:

## Test B: Adaptive Quick Scan

Route pool:

- `BYEDPI_SC_01`
- `BYEDPI_SC_02`
- `BYEDPI_SC_03`
- `BYEDPI_SC_04`
- `TPWS_SC_01`

Goal:

Check whether quick scan finds a better route than static `BYEDPI_SC_01`.

This test validates the advanced/manual path. The normal user path should use the same route profiles automatically through `NetworkRouteManager.selectRouteForDownload()`.

Procedure:

1. Stop or finish active playlist download first.
2. Open Settings / Network Lab.
3. Run Quick Scan.
4. Record all `SC_ROUTE_BENCHMARK_RESULT` rows.
5. Record `SC_ROUTE_BENCHMARK_WINNER`.
6. Download the same test dataset.
7. Compare `SC_ROUTE_RESULT` against static baseline.

Benchmark results:

| Strategy | Success | Metadata ms | First byte ms | Sample ms | Bytes | Speed B/s | Score | Notes |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | --- |
| BYEDPI_SC_01 |  |  |  |  |  |  |  |  |
| BYEDPI_SC_02 |  |  |  |  |  |  |  |  |
| BYEDPI_SC_03 |  |  |  |  |  |  |  |  |
| BYEDPI_SC_04 |  |  |  |  |  |  |  |  |
| TPWS_SC_01 |  |  |  |  |  |  |  |  |

Winner:

- Strategy:
- Score:
- Reason:

Download results:

| Track | Strategy | Metadata ms | First byte ms | Download ms | Bytes | Speed B/s | Result | Notes |
| --- | --- | ---: | ---: | ---: | ---: | ---: | --- | --- |
| 1 |  |  |  |  |  |  |  |  |
| 2 |  |  |  |  |  |  |  |  |

Summary:

- Successful:
- Failed:
- Average download ms:
- Average speed B/s:
- Median first byte ms:
- Compared with static baseline:

## Test C: Adaptive Deep Scan

Route pool:

- Fast Pool;
- Extended Pool.

Goal:

Check whether extended routes help when fast pool is slow or unstable.

Procedure:

1. Run Deep Scan only when active download is stopped/finished.
2. Record all `SC_ROUTE_BENCHMARK_RESULT` rows.
3. Confirm whether any `BYEDPI_EXT_*` route wins or becomes a useful backup.
4. Download a small sample from the same dataset.

Results:

| Strategy | Success | Metadata ms | First byte ms | Sample ms | Bytes | Speed B/s | Score | Notes |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | --- |
| BYEDPI_EXT_01 |  |  |  |  |  |  |  |  |
| BYEDPI_EXT_02 |  |  |  |  |  |  |  |  |
| BYEDPI_EXT_03 |  |  |  |  |  |  |  |  |
| BYEDPI_EXT_04 |  |  |  |  |  |  |  |  |

Summary:

- Extended route winner:
- Useful backup:
- Any route to disable:
- Notes:

## Test D: Persistence

Goal:

Verify that the selected route survives restart and is reused without forcing a benchmark on startup.

Procedure:

1. Run Quick Scan or Deep Scan.
2. Confirm winner is saved.
3. Force stop app.
4. Open app.
5. Confirm startup is immediate.
6. Confirm `SC_ROUTE_SELECT` chooses stored route from profile.

Results:

- Stored route:
- After restart selected route:
- Startup blocked by benchmark: yes/no
- Notes:

## Test F: First-Use Automatic Discovery

Goal:

Verify that a normal user can press Download without opening Settings, and the app still discovers or uses a route automatically.

Procedure:

1. Clear route profiles only in a test install.
2. Open app.
3. Do not open Network Lab.
4. Start a download.
5. Confirm `SC_ROUTE_AUTODISCOVERY_START reason=no_profile`.
6. Confirm either `SC_ROUTE_AUTODISCOVERY_WINNER` or `SC_ROUTE_AUTODISCOVERY_FALLBACK`.
7. Confirm `SC_DOWNLOAD_START` follows and the download continues.

Results:

- Discovery started:
- Discovery winner:
- Fallback used:
- Time added before download:
- Download succeeded:
- Notes:

## Test E: Fallback

Goal:

Verify route fallback when active route fails.

Procedure:

1. Use a known failing or unstable route if available.
2. Start download.
3. Confirm fallback log appears.
4. Confirm download continues or retries through backup.

Results:

- Failed route:
- Backup route:
- User-visible failure: yes/no
- Download recovered: yes/no
- Notes:

## Success Criteria

Mark real-world effectiveness complete only if:

- Adaptive route is equal or faster than static `BYEDPI_SC_01` on the same dataset, or it has fewer failures/timeouts.
- Quick Scan does not block first app launch.
- First-use automatic discovery works from normal Download flow without opening Settings.
- Manual benchmark does not run during active downloads.
- Route profile persists after restart.
- Download after route selection uses the selected route.
- Failed route can switch to a backup route.

## Current Known Evidence

Current verified logs show route stats are collected, but they do not yet prove adaptive improvement:

- `SC_ROUTE_SELECT strategy=BYEDPI_SC_01 source=profile`
- `SC_ROUTE_RESULT strategy=BYEDPI_SC_01 ...`
- example downloads on `BYEDPI_SC_01`: about 24s for 7.0 MB and 28s for 3.3 MB.

Conclusion:

Network route bottleneck is real. Adaptive engine still needs A/B benchmark before it can be marked release-complete.
