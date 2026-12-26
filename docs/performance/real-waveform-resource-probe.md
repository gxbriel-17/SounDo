# Real library waveform probe

The benchmark variant ran on the owner's connected Android device against
three existing MediaStore tracks over 100 seconds. It opened the original
content URIs read-only. No audio or track identities are recorded.

APK SHA-256
`173735146F00E973C9D9D11F269BC557BC27356D6B682FC9C5A91BA40DE0E7C2`

The probe calls the generator directly twice per track, bypassing the
waveform disk and memory caches. These are consecutive decode times, not
cold filesystem measurements or cache-hit latency.

| Sample | First decode ms | Second decode ms | Cancellation ms, including scheduling | FD before/after cancellation |
| --- | ---: | ---: | ---: | --- |
| 1 | 927 | 850 | 30 | 137/137 |
| 2 | 11324 | 10864 | 51 | 144/144 |
| 3 | 12320 | 12093 | 53 | 144/144 |

All six decodes returned complete profiles. Cancellation used a 25 ms
timeout followed by one second of cleanup observation. Process-wide FD
counts rose from 96 to 134 on the first decode and reached 144 during
subsequent decodes. This short run cannot establish whether the increase
is a leak. Longer repeated runs and per-resource inspection remain needed.
The probe does not test cached rendering or GPU behavior.

The benchmark receiver accepts START_WAVEFORM_AUDIT and
READ_WAVEFORM_AUDIT under the com.gxbriel.soundo.benchmark.action prefix.
Read until the result is no longer running. The benchmark package must
already have the user's library indexed.
