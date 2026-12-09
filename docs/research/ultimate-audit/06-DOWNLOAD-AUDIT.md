# Download and network audit

## Evidence from SounDo

`DownloadRepository` is a 935-line process singleton with `SupervisorJob + Dispatchers.IO`, search `StateFlow`, generation-based stale-result suppression, parallel providers, a quick queue and fallback route logic. `PlaylistDownloadOrchestrator` owns playlist execution; `YtDlpRuntimeManager` serializes yt-dlp with a mutex and process IDs. `StorageManager` commits to MediaStore using `IS_PENDING`. Existing #98/#99/#100 work addresses current P0. No live downloads were performed.

## Proven upstream patterns

* [Seal DownloaderV2](https://github.com/JunkFood02/Seal/blob/5a4f5fb920e668424b4ffffa321d36f269c2e019/app/src/main/java/com/junkfood/seal/download/DownloaderV2.kt): task-oriented download state, cancellation/queue backup. **EXPERIMENT** against #67 fake-provider cancellation + process-restart cases. GPL-3.0; no code reuse.
* [YTDLnis DownloadWorker](https://github.com/deniscerri/ytdlnis/blob/829825960f87542e6caf7b1172a2ec3aafbc6548/app/src/main/java/com/deniscerri/ytdl/work/DownloadWorker.kt), [DownloadDao](https://github.com/deniscerri/ytdlnis/blob/829825960f87542e6caf7b1172a2ec3aafbc6548/app/src/main/java/com/deniscerri/ytdl/database/dao/DownloadDao.kt): persisted queue/task records and terminal work management. **EXPERIMENT** with SounDo's existing persistence; avoid second source of truth. GPL-3.0.
* [wrapper YoutubeDL.kt](https://github.com/yausername/youtubedl-android/blob/d725d5c9a18c3a99a13ee0308bf78275dc310760/library/src/main/java/com/yausername/youtubedl_android/YoutubeDL.kt): process/executable abstraction and result handling. Compare runtime version/exit semantics, not wrapper updates by assumption. GPL-3.0.
* yt-dlp upstream current stable `2026.12.06` at manifest timestamp; SounDo runtime is pinned around `2026.08.19`. SounDo build script can fall back to `latest` and checks file size only. **ADOPT** reproducible provenance work (fixed version + published SHA-256 + fail closed, atomic temp validation, documented offline behavior); perform as a separate narrow issue/PR with ABI and license review.

## Acceptance, linked to #98 and #67

Keep classification separate: provider unsupported/unavailable, preview-only/unknown duration, network route failure, transfer interruption, decode/metadata mismatch, MediaStore commit failure. A successful process exit does not prove complete playable audio. Follow existing authorized fixture criteria on #98; no rights bypass or preview promotion. Use deterministic fake-provider tasks for 1/10/50/500 task scale; record throughput/timing only when actually measured. #99 and #100 are both open draft PRs with heavy overlap; review combined diff and preserve unique regression tests before consolidation; don't close either based on this audit alone.
