# Architecture V1.1 real-library validation

PR 303 was merged while the second measurement series was running. This follow-up removes the unproven remembered click modifier from Library rows.

Five alternating pairs on 380 indexed real MediaStore rows used the already installed benchmark package. Only that package was updated with matching signatures and unchanged Room schema. No production data or audio was removed. One real track was played in the preceding session; playability of all 380 was not established.

| Window | Metric | Baseline | Candidate |
|---|---|---:|---:|
| Process cold | PSS KiB | 224809 | 225261 |
| Process cold | GL KiB | 8658 | 8658 |
| Process cold | CPU ms | 5556 | 5568 |
| Process cold | Deadline misses | 5.1% | 5.9% |
| Process cold | Deadline P99 ms | 24.33 | 24.74 |
| Warm | PSS KiB | 222728 | 226468 |
| Warm | GL KiB | 8662 | 8662 |
| Warm | CPU ms | 5264 | 5360 |
| Warm | Deadline misses | 4.2% | 4.2% |
| Warm | Deadline P99 ms | 19.56 | 13.05 |

Results are medians of per-window values. Raw aggregates: ui-v2/v11-fixed-real-results.json. Process cold means a force-stopped app, not a flushed disk cache. Disk cache, temperature and background processes were not controlled. Gfxinfo deadline delta is a proxy. CPU frame duration and GPU execution time were not measured. These results do not establish a memory or speed improvement.

Baseline source bec15aecb269b7920ad82d2043dbabb86724e4a1, benchmark APK SHA256 B3B832F84AE89D608EE3B9F14AEBF51BC16AB3C5FC15C04D00C13946FE5D28E0. Fixed candidate APK SHA256 F26B502DF075496BABE058E433E314401025FC7162AF30533A4D53D514ECFB49.
