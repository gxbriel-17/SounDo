# Library scroll and screen compositing

The scaffold previously forced a full-screen offscreen compositing layer.
The candidate removes that constraint and lets Compose choose compositing.
The benchmark used the isolated benchmark package, 40 synthetic tracks and
active playback on an ARM64 Android 14 TrebleDroid device. Each run used
five warm fling iterations with the existing baseline profile.
The benchmark disabled Aurora. The ad banner was present, and its content
could vary between runs.

| Run | CPU frame P50 / P95 / P99 ms | Frame overrun P50 / P95 / P99 ms |
| --- | --- | --- |
| Baseline | 19.6 / 35.5 / 39.4 | 13.8 / 29.7 / 36.3 |
| Candidate | 19.9 / 32.2 / 35.4 | 12.7 / 27.6 / 38.2 |
| Baseline repeat | 28.8 / 35.4 / 37.8 | 24.9 / 29.0 / 38.2 |

The candidate removed the forced full-screen layer from the trace. Frame
overrun P95 improved modestly in this run, while P99 did not consistently
improve. GPU fence waits remained significant. These measurements do not
establish a general GPU speedup. Raw traces are retained outside the repository.

The settled library screen was inspected on the device in Dark, Light and
Mint. Light and Mint before/after screenshots had negligible pixel differences
in the static content area, excluding the system bars and ad banner. Library
projection and player seek gesture tests passed on the candidate. Motion
parity and a broader allocation profile remain unverified.

## Process allocation window

The benchmark-only receiver can capture process-wide ART allocated bytes,
GC count, CPU time and wall time around a manually controlled window.
The receiver is available only in the isolated benchmark package.

On ARM64 Android 14, five warm runs used the private 40-track fixture,
two up/down swipe pairs per run, without diagnostic composition counters.
Median wall time was 3090 ms, CPU time 4039 ms and allocated bytes
3,178,544. Individual allocation samples were 3,276,848, 3,178,544,
3,375,152, 3,080,240 and 3,178,544 bytes. One GC occurred in the third
run. These process-wide values include input and receiver overhead.
No matched baseline allocation measurement was captured.

A separate five-run diagnostic window recorded 19–23 track row
compositions and 19–23 artwork request builds, with 11–13 unique rows
and 6–8 unique artwork URLs. Diagnostic counters themselves add overhead.
