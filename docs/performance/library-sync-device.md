# Library synchronization resource audit

The benchmark-only audit window counts Room SQL statements, materialized track
and stamp rows, and MediaMetadataRetriever creations during a forced storage
sync. No SQL text or media identifiers are collected. The benchmark broadcast
is available only in the benchmark variant.

## Device measurement

A connected Android device with the owner's existing media library was used.
No audio files were created, modified, or replaced. Both builds used Room schema
16. Three consecutive forced syncs were complete in each build. The baseline
was d53e795 plus audit instrumentation. The candidate adds targeted stamp
lookups and guarded deletion using the scan snapshot. The benchmark APK
SHA-256 for the candidate was
`910C45B02FA22822D3F4C5317DEFDAB69162D184ABFBAF91CF74402CAE4879C9`.

| Build | SQL statements | Track rows | Stamp rows | Retrievers | Elapsed ms |
| --- | --- | --- | --- | --- | --- |
| Baseline | 10 / 10 / 10 | 377 / 377 / 377 | 377 / 377 / 377 | 359 / 2 / 2 | 4344 / 2140 / 2141 |
| Candidate | 9 / 9 / 9 | 377 / 377 / 377 | 0 / 0 / 0 | 359 / 2 / 2 | 4375 / 2172 / 2157 |

Elapsed time includes two-second polling and broadcast overhead. These
sequential runs do not establish a latency improvement. The first run in each
series incurred many more retriever creations. The full track snapshot and
MediaStore scan remain. This measurement covers an unchanged library, not
the addition of a new MediaStore item. The targeted reconciliation path has
a separate database safety test for concurrent updates and other origins.

For reproducibility, send the benchmark receiver actions
`com.gxbriel.soundo.benchmark.action.START_LIBRARY_SYNC_AUDIT` and
`com.gxbriel.soundo.benchmark.action.FINISH_LIBRARY_SYNC_AUDIT` with
`adb shell am broadcast --receiver-foreground -n
com.gxbriel.soundo.benchmark/com.gxbriel.soundo.benchmark.BenchmarkPlayerReceiver`.
Poll the finish action until it returns result 1. Start each window only after
the prior one has finished.
