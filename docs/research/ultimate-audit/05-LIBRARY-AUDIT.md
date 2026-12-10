# Library and playlists audit

## Current SounDo

`LibraryRepository.kt` (1,215 lines) owns Room observers/state, playlist operations, MediaStore reconciliation, downloaded-track identity, artwork metadata and cleanup. Reads/writes frequently move to IO; observables are StateFlow. `StorageManager` uses MediaStore `IS_PENDING` publication and scoped relative paths. This existing architecture provides a safety foundation; inspect each cleanup path before altering it because user data is involved.

## Upstream comparison

* [Auxio](https://github.com/OxygenCobalt/Auxio/tree/a4ce8f4d925cac92655e4bf18f0c6ac5fedc4c59/app/src/main/java/org/oxycblt/auxio) structures a local-first library with explicit media models and playback queue. **EXPERIMENT** compare scan/query boundaries and sort invariants against #58; GPL-3.0, no copying.
* [Gramophone](https://github.com/FoedusProgramme/Gramophone/tree/ab0099ffea244c8b9913df6c37b9665cc55be708/app/src/main/java/org/akanework/gramophone) integrates Android MediaStore and service playback. **ALREADY IMPLEMENTED** core platform contract; compare access-grant and rescan handling. GPL-3.0.
* [Phonograph Plus](https://github.com/chr56/Phonograph_Plus/tree/fc84e5e916b4d4e1a5616911b089943e69c62016/app/src/main/java) contains mature local-library and tag editing flows. **NOT INVESTIGATED** full metadata editor; candidate for #58 only if owner scope adds it. GPL-3.0.
* [Now in Android](https://github.com/android/nowinandroid/tree/2982e63cb691ad49cd009aab43dc206fee6699c2) demonstrates repository and immutable UI state patterns. **REJECT** wholesale modular architecture port because domains differ; adapt only testable state boundaries, Apache-2.0.

## Risks to verify

1. `LibraryDao.observeTracks()` / `getTracks()` select `*` and return `List<TrackEntity>` sorted by `createdAt DESC`; `LibraryRepository.observeTracks()` keeps a full-list `StateFlow` and converts list snapshots for consumers. `TrackEntity` declares only a unique `fileUri` index, not `createdAt`. `playlist_tracks` has composite primary key `(playlistId, trackId)`, which supports playlist filtering, but `playlistTrackIds()` and `getTracksForPlaylist()` additionally sort by `position` without a dedicated position index. This is a scale hypothesis, not a measured bottleneck. Use Room-exported schema and SQLite `EXPLAIN QUERY PLAN`, then a repeatable synthetic library/playlist dataset to check sort temp storage, invalidation cost, allocations and first visible row before proposing Paging or a migration. No schema/query-plan benchmark was run here.
2. `LibraryDao.reconcileStorageScan()` reads all `(id, updatedAt)` stamps into memory, creates maps/sets, and deletes stale IDs in batches of 500 inside `@Transaction`. This is deliberate to protect concurrent updates and avoid oversized `IN` clauses. Measure scan peak memory/transaction duration at representative library sizes before redesign; preserve the update timestamp guard and playlist references.
3. Verify MediaStore URI permission loss/missing-file transition never removes playlist metadata unexpectedly; test synthetic rows/fake resolver, never delete user's tracks.
4. Favorites creation uses hard-coded display title in repository; check localization flow and existing migrations before changing.
5. Compare library header and playlists UI against approved Anya direction. No visual alternatives are approved by this technical audit; #7/#92 remain Design Lead scope.

**Decision:** keep one library repository for now; issue #58 owns safe unified local/offline library. Consider extracting MediaStore reconciliation only after focused tests pin transaction and missing-URI behavior.
