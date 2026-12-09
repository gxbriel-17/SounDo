# Adoption matrix and comparative snapshot

Decision labels: **ALREADY IMPLEMENTED**, **EXPERIMENT**, **ADOPT**, **REJECT**, **DEFER**, **NOT INVESTIGATED**. Code reading does not equal performance measurement. GPL references are idea-only until counsel/maintainer licensing review.

| Area / upstream + exact source | Current SounDo | Decision | Next validation / issue |
|---|---|---|---|
| Queue execution — Seal `DownloaderV2.kt` (`5a4f5fb`); YTDLnis `DownloadWorker.kt`, `DownloadDao.kt` (`8298259`) | playlist session persists in Room; quick downloads use a process-local FIFO | ADOPT narrow single-flight guard in #99 (`dba14d0`): `Mutex` protects queue and worker ownership, cancellation cleanup restarts pending work. This is an independent Kotlin adaptation, not copied GPL code. Full durable quick-task recovery remains EXPERIMENT. | #67/#98; 184 unit tests pass on exact PR #99 head; add deterministic queue cancellation/race coverage and process-restart cases |
| yt-dlp wrapper — `YoutubeDL.kt` (`d725d5c`) | wrapper 0.18.1, mutex/process IDs, local binary | ADOPT provenance checks; compare execution result semantics | #98; GPL-3.0 reference only |
| Media session — AndroidX demo service (`8c6678b`) | Media3 1.5.1 service and controller, exact seek/checkpoint | ALREADY IMPLEMENTED core; EXPERIMENT lifecycle parity | #83/#12; Apache-2.0 |
| Local music library — Auxio and Gramophone (`a4ce8f4`, `ab0099f`) | Room + MediaStore reconciliation and playlists | ALREADY IMPLEMENTED fundamentals; EXPERIMENT scale/URI failure cases | #58 |
| Queue persistence — Retro queue store (`41af88d`) | mailbox/processor/restore guard | REJECT copy; compare regression scenarios | #83; GPL-3.0 |
| Native waveform — Namida C, Amplituda, BBC (`226bab7`, `7f92508`, `9edb233`) | remote + native/FFmpeg/PCM, bounded caches | EXPERIMENT controlled A/B by assigned owner | #94; licenses vary |
| Canvas waveform | Compose Canvas path, bounded peak arrays | ALREADY IMPLEMENTED; measure invalidation/latency | #22/#23/#94, Anya owner |
| Baseline profile / benchmark | isolated `.benchmark`, baselineProfile plugin, profile source | ALREADY IMPLEMENTED structure; startup smoke only; profile coverage and Macrobenchmark unknown | #48/#63; compare real runs |
| Coil image pipeline | Coil3 3.0.4 | EXPERIMENT 3.7.0 isolated | dependency PR after measured compatibility |
| Compose architecture — Now in Android | two Gradle modules; large repositories | REJECT wholesale modularization; extract by tests | gradual seams, no mass rewrite |
| SounDo provider download integrity — #99 (`dba14d0`); overlap #100 (`0da8115`) | #99 open draft contains pinned yt-dlp asset + SHA-256, runtime provenance, provider/integrity changes, and serialized quick queue; #100 remains a separate open draft with overlapping provider changes | ADOPT in #99 pending #98 acceptance. Do not cherry-pick #100 wholesale: `DownloadRepository.kt` diff reintroduces raw URL, fingerprint, metadata/title, and exception logging where #99 uses `DownloadDiagnostics` sanitizers. Its metadata hunk also removes search-result duration overriding provider duration; evaluate that hunk separately. | `:app:testDebugUnitTest` passed on `dba14d0` (184 tests, 0 failures/errors/skips). Reconcile exact PR heads, preserve #100's Hitmo/provider regression tests, then run authorized full-track provider E2E; none is evidenced yet |
| Visual systems — Namida/Metrolist/OuterTune/Retro | product-specific Atmospheric UI in progress | EXPERIMENT only with Anya-selected reference/concept | #7/#92; no visual approval inferred |
| Symphonia/Media3/FFmpeg codecs | current Android Media3 and ytdlp/FFmpeg | NOT INVESTIGATED codec/ABI fit | isolate native dependency/license analysis |

## Competitive snapshot (source-read only)

| Product | Architecture | Playback | Library/download | Waveform | Perf evidence |
|---|---|---|---|---|---|
| SounDo | Android app + benchmark module; package-level seams | Media3 service/session, persistent queue | providers + Room/MediaStore | remote/local peaks + Canvas | profile setup exists; this audit did not run it |
| RetroMusic | Android local player | service/session queue | local library | not focus of this read | not measured |
| Namida | Flutter + native waveform component | rich queue/player | local library and caches | dedicated waveform native source | not measured |
| Auxio | Android local-first | explicit service/session | MediaStore-focused | not focus of this read | not measured |
| OuterTune / Metrolist | Compose/Kotlin (Metrolist KMP) | app-managed Media3 flow | service-oriented music source/local features | inspect by dedicated scope | not measured |
| Gramophone / Phonograph Plus | Android local-first | Media3/service integration | MediaStore, metadata, playlists | not focus | not measured |
| SoundCrowd | set-oriented music experience | set/queue management | source integration | dedicated Android waveform module | not measured |
| Seal / YTDLnis | Android download managers | n/a | durable tasks/queues; provider tools | n/a | not comparable |
| AndroidX / NIA / perf samples | official samples/libs | canonical Media3 examples | sample domains | n/a | provide measurement patterns, not SounDo results |

No defensible numeric TOP-30/TOP-15 rankings: useful items above are evidence-backed; remaining candidates should stay NOT INVESTIGATED until exact source/function and benefit are established. Visual and performance TOP lists are intentionally not padded. Asked Anya on [#94](https://github.com/gxbriel-17/SounDo/issues/94#issuecomment-7568367444) whether the FFmpeg observations are already covered by her current #94/#103 waveform work. Awaiting her review; no waveform changes were made.
