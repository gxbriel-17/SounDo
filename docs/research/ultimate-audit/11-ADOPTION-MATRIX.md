# Adoption matrix and comparative snapshot

Decision labels: **ALREADY IMPLEMENTED**, **EXPERIMENT**, **ADOPT**, **REJECT**, **DEFER**, **NOT INVESTIGATED**. Code reading does not equal performance measurement. GPL references are idea-only until counsel/maintainer licensing review.

| Area / upstream + exact source | Current SounDo | Decision | Next validation / issue |
|---|---|---|---|
| Queue execution — Seal `DownloaderV2.kt` (`5a4f5fb`); YTDLnis `DownloadWorker.kt`, `DownloadDao.kt` (`8298259`) | playlist session persists in Room; quick downloads use a process-local FIFO | ADOPT narrow single-flight guard from #99 into consolidation PR #109: `Mutex` protects queue and worker ownership; cancellation cleanup restarts pending work. Independent Kotlin adaptation, not GPL code. It prevents duplicate workers; it does not add parallel downloads. Full durable quick-task recovery remains EXPERIMENT. | #67/#98/#109; 189 unit tests + 1 synthetic device decode test pass on code head `3b664f5`; add queue cancellation/race and process-restart tests; measure before tuning concurrency |
| yt-dlp wrapper — `YoutubeDL.kt` (`d725d5c`) | wrapper 0.18.1, mutex/process IDs, local binary | ADOPT provenance checks; compare execution result semantics | #98; GPL-3.0 reference only |
| Media session — AndroidX demo service (`8c6678b`) | Media3 1.5.1 service and controller, exact seek/checkpoint | ALREADY IMPLEMENTED core; EXPERIMENT lifecycle parity | #83/#12; Apache-2.0 |
| Local music library — Auxio and Gramophone (`a4ce8f4`, `ab0099f`) | Room + MediaStore reconciliation and playlists | ALREADY IMPLEMENTED fundamentals; EXPERIMENT scale/URI failure cases | #58 |
| Queue persistence — Retro queue store (`41af88d`) | mailbox/processor/restore guard | REJECT copy; compare regression scenarios | #83; GPL-3.0 |
| Native waveform — Namida C, Amplituda, BBC (`226bab7`, `7f92508`, `9edb233`) | remote + native/FFmpeg/PCM, bounded caches | EXPERIMENT controlled A/B by assigned owner | #94; licenses vary |
| Canvas waveform | Compose Canvas path, bounded peak arrays | ALREADY IMPLEMENTED; measure invalidation/latency | #22/#23/#94, Anya owner |
| Baseline profile / benchmark | isolated `.benchmark`, baselineProfile plugin, profile source | ALREADY IMPLEMENTED structure; startup smoke only; profile coverage and Macrobenchmark unknown | #48/#63; compare real runs |
| Coil image pipeline | Coil3 3.0.4 | EXPERIMENT 3.7.0 isolated | dependency PR after measured compatibility |
| Compose architecture — Now in Android | two Gradle modules; large repositories | REJECT wholesale modularization; extract by tests | gradual seams, no mass rewrite |
| SounDo provider download integrity — former #99 (`2a30630`), #100 (`0da8115`), consolidated #109 (`3b664f5`) | #109 carries version/SHA-pinned yt-dlp, runtime provenance, decoded-to-EOS duration validation, provider attempt isolation, cancellation, sanitized diagnostics, safe MediaStore behavior, and single-flight queue ownership. Compatible preview/short-track regression cases from #100 are retained and aligned to the strict 5% completeness tolerance. | ADOPT for technical review in open draft #109. Deliberately omit #100's metadata-only half-duration replacement, weakened coroutine/HTTP byte-count cancellation checks, raw URL logging, and destructive MediaStore delete/overwrite path. #99/#100 are closed as superseded. | 189 unit tests and 1 synthetic device decode test passed on `3b664f5`; `:app:assembleBenchmark` passed; no authorized full-length SoundCloud/Hitmo/RuTube E2E yet. Keep #98 open. |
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
