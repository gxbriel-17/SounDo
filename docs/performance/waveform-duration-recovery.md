# Waveform container duration recovery

The isolated debug QA package ran
`WaveformCacheLatencyDeviceTest#recordsDownloadedLibraryLatencyWithoutDeletingCache`
with `runLibraryWaveform=true` on the owner's existing library. No source
audio was modified. The test passed on three uncached tracks after fixing
the MediaCodec fallback.

Two containers reported 10,008 ms while their audio timestamps extended
to approximately 205,705 and 118,050 ms. The old implementation allocated
a ten-second profile and correctly rejected it as incomplete. The fallback
now walks audio sample timestamps before allocating the profile, then
rewinds the extractor and decodes. The scan shares the generation deadline
and checks cancellation periodically. Invalid or incomplete results remain
uncached.

| Sample | Cold generation ms | RAM p50 ms | Disk p50 ms |
| --- | ---: | ---: | ---: |
| 1 | 33142 | 36 | 43 |
| 2 | 18973 | 20 | 42 |
| 3 | 18762 | 40 | 42 |

These are debug QA measurements, not release performance numbers.
The existing test selects uncached library tracks and writes only the
isolated QA package's waveform cache. Results depend on device load.
