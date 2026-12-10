# SounDo performance work

Issue: [#48](https://github.com/gxbriel-17/SounDo/issues/48)

## Current state

- Source baseline for this work: `6a2ceac9727316e69cc65f78acc32f68678aa357`.
- Product package: `com.gxbriel.soundo`.
- Benchmark package: `com.gxbriel.soundo.benchmark`, signed with the local debug key and isolated from production app data.
- App build type: `benchmark`, non-debuggable, profileable, R8-minified, release resource shrinking, debug-signed.
- Macrobenchmark and Baseline Profile infrastructure covers cold startup, Home/Library transitions, and the search-focus position regression.
- A local exploratory run completed on one TrebleDroid GSI. It is not a representative stock-device baseline; no budgets or release performance claims are set from it.
- No budgets are enabled yet. Set them only after a stable, repeated baseline on the agreed device classes.

## Latest local run

- Code under test: PR #51 head synced with `origin/master` at `f7a1a787e591dfe95bb9504791befa4f92c62903`, plus the checked-in first-party source profile.
- Benchmark APK SHA-256: `CB1B36D96BF65792267E7DFC421E00D897647E056B2B196784D1DF186DBDAD65`.
- Device: TrebleDroid with GApps GSI, Android 14 / API 34, ARM64, 8 CPU cores, 8 GB RAM. CPU was not locked; sustained performance mode was off. The GSI is not a supported stock-device class.
- `:benchmark:connectedBenchmarkBenchmarkAndroidTest`: `OK (6 tests)`; the Baseline Profile generator test is expected to be skipped by the Macrobenchmark test variant.
- Five cold-start iterations: median TTID 777.25 ms with the SounDo profile and 753.76 ms without it. Coefficients of variation were 16.4% and 14.3%; this run shows no measurable startup benefit.
- The search-focus position regression passed on the same APK. The APK build was verified to contain first-party rules, including `com.gxbriel.soundo.MainActivity`, in the merged profile.
- Raw metrics and Perfetto traces remain in the ignored `benchmark/build/outputs/connected_android_test_additional_output/` directory. They include local device/build metadata; inspect and sanitize before sharing.

## Build and run

Build the isolated app and the instrumentation APK without installing anything:

```powershell
./gradlew :app:assembleBenchmark :benchmark:assembleBenchmarkBenchmark --no-configuration-cache
```

Generate the profile on an owner-provided ADB-authorized Android 13+ physical device. Check `adb devices -l` and set both the ADB serial and Gradle serial so the connected task is limited to that device; this task targets only the `.benchmark` package and its instrumentation APK:

```powershell
$env:ANDROID_SERIAL = "<exact-serial>"
./gradlew :benchmark:collectNonMinifiedBenchmarkBaselineProfile `
  --project-prop 'android.injected.device.serial=<exact-serial>' `
  --no-configuration-cache
```

The checked-in app profile is the first-party rule extract at `app/src/main/baseline-prof.txt`. Profile generation writes raw output under `benchmark/build/outputs/connected_android_test_additional_output/`; inspect and update the source profile deliberately after a new capture.

Run the Macrobenchmark suite with the same selected serial:

```powershell
$env:ANDROID_SERIAL = "<exact-serial>"
./gradlew :benchmark:connectedBenchmarkBenchmarkAndroidTest `
  --project-prop 'android.injected.device.serial=<exact-serial>' `
  --no-configuration-cache
```

Root AGENTS.md §6.2 permanently permits routine, non-destructive QA on owner-provided ADB-authorized phones and emulators. No per-run approval, backup, or APK-hash authorization is required. Run `adb devices -l`, select the exact connected serial with status `device`, and pass it to every ADB/Gradle connected command. Record the APK SHA-256 as reproducibility evidence. Keep serials and personal data out of public reports. The project config sets `device_frozen: false`; honor any later explicit owner freeze. Keep the benchmark package isolated from `com.gxbriel.soundo`; never clear, replace, or restore a production install or user data.

Macrobenchmark produces per-iteration metrics and traces under `benchmark/build/outputs/connected_android_test_additional_output/` and test reports under the module build directory. Preserve unmodified raw artifacts locally; before attaching anything to GitHub, remove personal identifiers and inspect trace metadata. Record exact device model/API/ABI, active refresh rate, brightness, thermal/power state, language/theme, app commit and APK hash, scenario version, compilation mode, iteration count, and any excluded iterations.

The initial navigation case is a smoke-sized CUJ and the app's newly isolated library is empty. It does **not** substitute for the issue's populated-library, search-results, player morph, queue, settings/theme, long-session, audio-underrun, or waveform cases. The waveform implementation is owned by `gxbriel-17`; his agents may extend the benchmark using the stable waveform contract and fixture, coordinating concurrent edits.
The benchmark fixture explicitly denies `READ_MEDIA_AUDIO` to its isolated package and dismisses any first-run permission dialog by denying it. This prevents the profile run from reading files from the connected phone's personal audio library.

## Quality Kit

Use the single project config at [`GXBRIEL-Android-Quality-Kit-v5.0/config/soundo-quality.json`](../../GXBRIEL-Android-Quality-Kit-v5.0/config/soundo-quality.json). The generic `android-quality.json` remains an upstream/example config and must not be used for SounDo. The project config intentionally has no performance budgets and allows routine non-destructive QA under root AGENTS.md §6.2. Select an exact connected serial and use the isolated benchmark package. The Quality Kit's generic device defaults do not override the SounDo root AGENTS.md.

Validate the project config as JSON before using it. `config-audit` is for comparing two independently maintained configs (for example, two host copies), not a one-file self-test. Useful offline source scan:

```powershell
python GXBRIEL-Android-Quality-Kit-v5.0/tools/android-quality/quality4.py source . --out $env:TEMP/soundo-source.json
```

Source scan output is heuristic only. Synthetic Kit examples are not device evidence. Do not run `connected` tasks through the Quality Kit build runner.

## Android skills provenance

Use the official Android Skills repository at commit `34c494c3338b336e14c8b7af7f64da7c119a7884`: [Compose performance](https://github.com/android/skills/tree/34c494c3338b336e14c8b7af7f64da7c119a7884/jetpack-compose/jetpack-compose-performance), [Android Profiler](https://github.com/android/skills/tree/34c494c3338b336e14c8b7af7f64da7c119a7884/profilers/android-profiler), [R8 analyzer](https://github.com/android/skills/tree/34c494c3338b336e14c8b7af7f64da7c119a7884/performance/r8-analyzer), [ANR audit](https://github.com/android/skills/tree/34c494c3338b336e14c8b7af7f64da7c119a7884/performance/anr-audit-and-fix), and [testing setup](https://github.com/android/skills/tree/34c494c3338b336e14c8b7af7f64da7c119a7884/testing/testing-setup). Preserve upstream files, references, and license when installing the skills; do not vendor partial copies into this repository.

On this workstation the skills are provided by the Codex `android-skills` plugin, version `1.0.25`; task-specific updates are recorded in the PR. Availability and discovery on the second PC remain unverified until that host is accessible.

Official Android references: [Macrobenchmark](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview), [Baseline Profiles](https://developer.android.com/topic/performance/baselineprofiles/create-baselineprofile), [Compose performance](https://developer.android.com/develop/ui/compose/performance), and [FrameTimingMetric](https://developer.android.com/reference/androidx/benchmark/macro/FrameTimingMetric).
