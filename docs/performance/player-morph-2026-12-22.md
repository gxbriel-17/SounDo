# Player morph measurements

The existing isolated Macrobenchmark ran five iterations per scenario on an
ARM64 TrebleDroid Android 14 device using partial compilation and its required
baseline profile. The fixture uses synthetic local audio. The baseline was
`8d163b4`, the first artwork fix was `55d8abb`, and the placement-layer
revision was `dffbe24`. The intervening playback changes do not alter the
measured player transition.

| Scenario and revision | CPU P95 ms | Overrun P50 / P95 / P99 ms |
| --- | ---: | ---: |
| Open, baseline first run | 59.1 | 25.2 / 81.8 / 164.4 |
| Open, first fix | 172.0 | 67.8 / 212.5 / 239.3 |
| Open, placement layer | 112.7 | 33.4 / 205.0 / 254.8 |
| Open, baseline repeat | 117.4 | 68.3 / 218.3 / 253.5 |
| Collapse, baseline | 45.6 | 21.6 / 54.8 / 77.3 |
| Collapse, placement layer | 33.9 | 8.3 / 39.5 / 94.0 |

The opening baseline varied substantially between runs. These sequential
measurements do not establish a reliable speedup. GPU completion, allocation
counts, and additional theme and rapid-reversal scenarios remain unverified.
The placement layer keeps artwork child constraints stable and reports a
small unclipped anchor to its parent. The physical-device playback UI test
passed for mini artwork bounds, expansion, seeking, and collapse.

The investigation used the project soundo-performance workflow, the installed
jetpack-compose-performance and android-profiler skills, and the existing
player Macrobenchmark. Raw traces remain local.

## Trace analysis, 22 December

Perfetto Trace Processor was used on the five saved traces per scenario.
The table reports medians of per-trace sums for the benchmark app process.
These sums cover the entire captured trace, including setup. GPU wait slices
measure completion waits, not GPU execution time. Overlapping slices may
contribute to the sum.

| Scenario | Revision | Measure/layout ms | Measure/layout count | GPU wait ms |
| --- | --- | ---: | ---: | ---: |
| Open | baseline | 35.8 | 21 | 631.0 |
| Open | baseline repeat | 37.5 | 20 | 366.2 |
| Open | placement layer | 37.1 | 14 | 505.6 |
| Collapse | baseline | 10.1 | 21 | 389.1 |
| Collapse | placement layer | 12.8 | 22 | 363.4 |

Opening showed fewer measure/layout slices with the placement layer.
Total layout time and GPU waits vary across runs. These traces do not
establish a reliable GPU speedup or isolate artwork-only costs.
