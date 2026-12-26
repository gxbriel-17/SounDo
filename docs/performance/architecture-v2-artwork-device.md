# Architecture V2 real-library scroll comparison

Five alternating baseline/candidate pairs on the isolated benchmark package,
using the owner's MediaStore library. The device reported 380 audio rows,
379 with positive duration and all 380 with positive size. These metadata
counts do not prove every file is playable. No audio was copied or deleted.

Baseline source `acd0889`, APK SHA-256
`287B2D70A9800B208736491FBC930B9872648CC8A2E36D2CD870B8779D6CC310`.
Candidate source `8b843af`, APK SHA-256
`9186722A6FD0A6CDE415D9151750D9F2F09605DA1E27D0132716DB9FB1044290`.
Both used the profileable benchmark variant and matching installed signing
certificate. The production package was untouched.

Median of five windows per phase. Deadline values are milliseconds.

| Window | PSS KiB | Native KiB | CPU ms | Allocated bytes | GC | Miss fraction | P95 | P99 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Process-cold baseline | 221001 | 37457 | 5550 | 2965736 | 0 | .059 | .49 | 24.77 |
| Process-cold candidate | 218652 | 39293 | 5608 | 2932976 | 0 | .050 | -.50 | 23.67 |
| Warm baseline | 227792 | 46906 | 5454 | 2916400 | 0 | .034 | -2.32 | 8.00 |
| Warm candidate | 229511 | 50181 | 5306 | 2850816 | 0 | .059 | .22 | 24.20 |

The scenario uses four library swipes per window. Cache and thermal state
were not fully controlled. Warm deadline results worsened, so this run
does not establish a speedup. It does not measure artwork network requests
or a new MediaStore insertion. The subsequent artwork repair commit was
not present in the measured candidate. Raw traces remain local.
