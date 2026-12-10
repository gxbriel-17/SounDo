# Architecture audit

## SounDo at pinned base

Repository baseline is `c7d858cf90f1de8a60fc7e92668e72eebf863539`. Product code is a single `:app` plus `:benchmark`; boundaries are packages rather than many Gradle modules. `MainActivity.kt` owns broad UI orchestration; technical state also resides in process singletons. Static file sizes: `PlayerRepository.kt` 1,166 lines, `LibraryRepository.kt` 1,215, `DownloadRepository.kt` 935, `PlaylistDownloadOrchestrator.kt` 700+ (current checkout). These are maintainability signals, not measured regressions.

### Dependency map

```mermaid
flowchart LR
 UI[MainActivity / Compose] --> DL[DownloadRepository]
 UI --> PR[PlayerRepository]
 DL --> NET[Provider + route/retry]
 DL --> STORE[StorageManager / MediaStore]
 DL --> LIB[LibraryRepository]
 LIB --> ROOM[Room DAO + entities]
 PR --> SVC[Media3 PlaybackService]
 PR --> QP[Queue persistence mailbox/processor]
 PR --> LIB
 UI --> WF[WaveformRepository]
 WF --> DEC[Native/FFmpeg/PCM decoder]
```

Existing strengths: service owns ExoPlayer/MediaSession; repository connects using `SessionToken`, restores persisted queue and keeps playback state; queue writes have mailbox/processor/restore guard; library reconciles Room with MediaStore; provider download engine separates provider selection from storage; waveform loader bounds response and validates HTTPS host/redirects.

## Upstream source checks and decisions

* [Auxio `MediaSessionHolder`](https://github.com/OxygenCobalt/Auxio/blob/a4ce8f4d925cac92655e4bf18f0c6ac5fedc4c59/app/src/main/java/org/oxycblt/auxio/playback/service/MediaSessionHolder.kt) is a useful focused seam around session lifetime. SounDo already centralizes session in `PlaybackService` and controller in `PlayerRepository`; **ALREADY IMPLEMENTED** conceptually. No transplant (Auxio GPL-3.0). Compare lifecycle tests, not class names.
* [AndroidX Media3 session demo](https://github.com/androidx/media/blob/8c6678b657ede1e7883fc164ef73ed483c7796c3/demos/session/src/main/java/androidx/media3/demo/session/PlaybackService.kt) is canonical session ownership example; **EXPERIMENT** against SounDo service for foreground lifecycle, controller commands, notifications and teardown. Project Media3 version 1.5.1 vs upstream release branch latest tag metadata 1.12.0-rc01; do not jump to RC, isolate stable upgrade analysis.
* [Seal DownloaderV2](https://github.com/JunkFood02/Seal/blob/5a4f5fb920e668424b4ffffa321d36f269c2e019/app/src/main/java/com/junkfood/seal/download/DownloaderV2.kt), [YTDLnis DownloadWorker](https://github.com/deniscerri/ytdlnis/blob/829825960f87542e6caf7b1172a2ec3aafbc6548/app/src/main/java/com/deniscerri/ytdl/work/DownloadWorker.kt), and [DownloadDao](https://github.com/deniscerri/ytdlnis/blob/829825960f87542e6caf7b1172a2ec3aafbc6548/app/src/main/java/com/deniscerri/ytdl/database/dao/DownloadDao.kt) demonstrate durable task records and per-work cancellation/resume. SounDo has playlist/session persistence and task state; **EXPERIMENT** a small deterministic fake-provider resume/cancel contract within #67/#98, not a rewrite. Both apps GPL-3.0; ideas only.
* [Now in Android](https://github.com/android/nowinandroid/tree/2982e63cb691ad49cd009aab43dc206fee6699c2) uses modular feature/data boundaries, but its product, backend and sync domain differ. SounDo's current two-module layout is reasonable; **REJECT** splitting into many modules solely to lower line counts. Extract a boundary only when independently tested/reused.

## Candidate seams

1. Split repository responsibilities incrementally: queue persistence vs controller/lifecycle in `PlayerRepository`; MediaStore reconciliation vs playlist CRUD in `LibraryRepository`; search orchestration vs active download task state in `DownloadRepository`. Keep public state contracts stable and issue-owned tests.
2. Make task lifetime explicit: owner scope, cancellation propagation, terminal-state persistence and bounded queue prefetch; connect to #67 and #98 rather than inventing a second queue.
3. Keep provider URL / rights classification separate from transport retry and from commit to MediaStore. A retryable TLS failure must not retry a rejected/preview asset as though it were a network failure.

Not established: deadlocks, leaks, ANRs, test coverage percentage or duplication severity. Require traces, test evidence or call-graph case before claiming them.
