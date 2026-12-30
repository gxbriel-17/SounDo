# Android Performance Analyzer and Perfetto

Use Android Performance Analyzer (APA) for visual inspection and PerfettoSQL
for reproducible analysis. APA is a desktop tool and is installed separately
from the Android application. Do not commit its distribution or device traces.

## Setup

- Download the stable Windows build from https://developer.android.com/android-performance-analyzer
  and verify its SHA-256 against the download page. Extract outside the repo.
- Set ANDROID_HOME to the installed Android SDK. Launch bin/apa64.exe and open
  a local .pftrace file. The workstation installation is under
  AndroidDev/Tools/AndroidPerformanceAnalyzer.
- Project skills live in .agents/skills. Use android-profiler for recording,
  perfetto for SQL and trace analysis, jetpack-compose-performance for UI,
  bitmap-memory-analyzer for image memory, anr-audit-and-fix for ANRs,
  r8-analyzer for shrinker rules, and soundo-performance for project gates.
  android-cli covers SDK and device tooling.
- On Windows run the bundled processor with Python:

      python .agents/skills/perfetto/bin/trace_processor --version
      python .agents/skills/perfetto/bin/trace_processor query TRACE.pftrace "SELECT name FROM process LIMIT 10;"

## Measurement practice

Select the authorized physical serial explicitly. Preserve production data and
playback. Use existing Quality Kit scenarios and comparable build variants,
device settings and datasets. Record baseline and changed traces before
attributing a regression. Keep raw traces outside Git because they may contain
private device information. Report unavailable metrics as unverified.

## Initial tool smoke

A 10-second system trace captured a hot return to the installed SounDo 1.2
on the connected physical device. APA opened the trace and PerfettoSQL
reported 236.4 ms for the hot startup and 5,710.1 ms of RenderThread CPU
across the capture. These values describe this single trace only. Frame
timeline attribution for the app was unavailable in the queried module.
The capture does not establish an improvement or identify a specific
Compose component. Capture a matched interaction trace before changing UI.
