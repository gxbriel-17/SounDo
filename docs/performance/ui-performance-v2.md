# UI Performance V2

## Method

Paired baseline and candidate benchmark APKs were tested on an Android 14 ARM64 60 Hz device with an isolated application ID and 377 synthetic local tracks. Five iterations per scenario, alternating APK order. The production installation and library were left untouched. The benchmark fixture is synthetic, so this does not establish performance on every real library.

Baseline source 49db4b70291cbfc00b299c2579f1e7855b7339a4. Paired APK SHA-256 baseline C753EC39ECE2371D8E70DE6155E527DDF454C62EAE0ACD1456B8F5EEB72EC30A, candidate 1DFC36F4CA9DE32A010B1CC297FEE01142A16459C0F8969EB00998D5128379D2. Later source refinements were compiled separately and are not covered by the paired measurements.

## Paired results

Values are medians across iterations. Draw-to-swap is a proxy, and deadline delta is derived from gfxinfo rather than Macrobenchmark FrameTimingMetric. Negative deadline delta indicates completion before the deadline. Frame counts are the observed gfxinfo buffer counts (capped at 120), not total rendered frames. Process counters include measurement receiver overhead.

| Scenario | APK | Frames range | Draw-to-swap p95 ms | Deadline p50 / p95 / p99 ms | PSS / GL KiB | Allocated KiB | GC |
|---|---|---:|---:|---:|---:|---:|---:|
| home_idle | baseline | 119–120 | 12.36 | -7.38 / 7.60 / 8.66 | 141773 / 9405 | 4064.8 | 0 |
| home_idle | candidate | 119–119 | 12.20 | -7.49 / -5.81 / -2.91 | 138911 / 8550 | 4176.3 | 0 |
| library_scroll | baseline | 118–119 | 27.50 | -6.84 / -0.93 / 13.89 | 150995 / 9318 | 4128.0 | 0 |
| library_scroll | candidate | 118–119 | 27.93 | -6.83 / -3.47 / 15.07 | 154231 / 10173 | 4144.0 | 0 |
| player_close | baseline | 57–79 | 27.23 | -8.87 / 6.42 / 9.01 | 210565 / 9318 | 544.0 | 0 |
| player_close | candidate | 61–84 | 27.91 | -7.85 / 1.96 / 9.26 | 211675 / 9318 | 624.0 | 0 |
| player_open | baseline | 44–76 | 49.32 | -5.68 / 23.74 / 46.09 | 204939 / 9318 | 912.0 | 0 |
| player_open | candidate | 53–76 | 46.67 | -6.13 / 14.08 / 29.40 | 204455 / 10173 | 912.0 | 0 |
| tabs | baseline | 91–105 | 34.84 | -7.35 / 12.87 / 62.77 | 141594 / 8934 | 6841.2 | 0 |
| tabs | candidate | 117–119 | 33.67 | -7.03 / 0.51 / 65.80 | 142132 / 8934 | 7129.2 | 0 |

## Aurora experiments

Same candidate APK, five three-second windows per mode. CPU is process-wide milliseconds, including receiver overhead. Lower resolution can change fidelity. The default remains the existing half-resolution rendering with a 60 fps cap.

| Mode | Frames | CPU ms | Allocated KiB | PSS / GL KiB | Janky frames |
|---|---:|---:|---:|---:|---:|
| current | 192 | 2315 | 368.3 | 95438 / 8550 | 0 |
| 30fps | 96 | 1532 | 576.3 | 93378 / 8550 | 95 |
| offscreen50 | 191 | 3253 | 1289.4 | 133049 / 8550 | 1 |
| offscreen25 | 192 | 2583 | 400.3 | 91953 / 8550 | 0 |
| offscreen12 | 192 | 3264 | 1352.0 | 129547 / 8550 | 0 |
| hold | 0 | 83 | 304.1 | 126536 / 10259 | 0 |

The 30 fps mode reduced process CPU but gfxinfo marked most frames janky. Holding the image removes animation. Lower offscreen sizes showed no consistent process CPU benefit in this experiment. No automatic quality selection is enabled.

## Visual evidence

![Baseline expanded player](ui-v2/baseline-expanded.png)
![Candidate expanded player](ui-v2/candidate-expanded.png)
![Dark](ui-v2/candidate-aurora-dark.png)
![Light](ui-v2/candidate-aurora-light.png)
![Mint](ui-v2/candidate-aurora-mint.png)

Screenshots show static states only. Player expansion, collapse, play/pause and track navigation were exercised on the isolated device. Audible seek alignment and animation parity were not established by these screenshots.

## Reproduction and limitations

Build the benchmark APK at the baseline and candidate revisions, then run `python tools/performance/ui_v2_device_probe.py SERIAL BASELINE_APK CANDIDATE_APK`. Install the candidate benchmark APK and run `python tools/performance/aurora_v2_probe.py SERIAL`. The probe uses fixed screen coordinates for the tested device. Raw results are written under `benchmark/build/perf-v2`.

The full connected Macrobenchmark run previously crashed when force-stopping the target also stopped instrumentation on this device. CPU frame duration percentiles, GPU execution time, startup TTFD, long-run leak behavior and 90/120 Hz behavior remain unverified. Run the connected suite on a compatible device and collect matched FrameTimeline/GPU traces before treating the full performance gate as passed.
