# Library and playlists audit

## Current SounDo

`LibraryRepository.kt` (1,215 lines) owns Room observers/state, playlist operations, MediaStore reconciliation, downloaded-track identity, artwork metadata and cleanup. Reads/writes frequently move to IO; observables are StateFlow. `StorageManager` uses MediaStore `IS_PENDING` publication and scoped relative paths. This existing architecture provides a safety foundation; inspect each cleanup path before altering it because user data is involved.

## Upstream comparison

* [Auxio](https://github.com/OxygenCobalt/Auxio/tree/a4ce8f4d925cac92655e4bf18f0c6ac5fedc4c59/app/src/main/java/org/oxycblt/auxio) structures a local-first library with explicit media models and playback queue. **EXPERIMENT** compare scan/query boundaries and sort invariants against #58; GPL-3.0, no copying.
* [Gramophone](https://github.com/FoedusProgramme/Gramophone/tree/ab0099ffea244c8b9913df6c37b9665cc55be708/app/src/main/java/org/akanework/gramophone) integrates Android MediaStore and service playback. **ALREADY IMPLEMENTED** core platform contract; compare access-grant and rescan handling. GPL-3.0.
* [Phonograph Plus](https://github.com/chr56/Phonograph_Plus/tree/fc84e5e916b4d4e1a5616911b089943e69c62016/app/src/main/java) contains mature local-library and tag editing flows. **NOT INVESTIGATED** full metadata editor; candidate for #58 only if owner scope adds it. GPL-3.0.
* [Now in Android](https://github.com/android/nowinandroid/tree/2982e63cb691ad49cd009aab43dc206fee6699c2) demonstrates repository and immutable UI state patterns. **REJECT** wholesale modular architecture port because domains differ; adapt only testable state boundaries, Apache-2.0.

## Risks to verify

1. Inventory all DAO queries, indices, invalidation and transaction sizes under large library; no scale benchmark performed.
2. Verify MediaStore URI permission loss/missing-file transition never removes playlist metadata unexpectedly; test synthetic rows/fake resolver, never delete user's tracks.
3. Favorites creation uses hard-coded display title in repository; check localization flow and existing migrations before changing.
4. Compare library header and playlists UI against approved Anya direction. No visual alternatives are approved by this technical audit; #7/#92 remain Design Lead scope.

**Decision:** keep one library repository for now; issue #58 owns safe unified local/offline library. Consider extracting MediaStore reconciliation only after focused tests pin transaction and missing-URI behavior.
