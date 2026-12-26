# Library resource efficiency

## Room schema 16 query plans

The earlier schema 9 audit was outdated. These plans use the checked-in
Room schema 16, including its actual indexes, in an empty host SQLite
database. They describe query access paths, not Android timings or row counts.
SQLite versions and data distribution may change the planner's choices.

| Query | Observed plan |
| --- | --- |
| downloadedBySource | SEARCH using index_tracks_sourceUrl |
| downloadedByIdentity | indexed sourceUrl and soundcloudId searches, temporary B-trees for ordering |
| downloadedByMetadataIdentity candidate page | SEARCH using tracks primary-key index for the id range; text predicates still filter candidates |
| delete by id | SEARCH using tracks primary-key index |
| delete by origin and updatedAt | SCAN tracks |
| isArtworkReferenced | covering searches on tracks.localArtworkUri, tracks.fileUri and playlists.localCoverUri |
| full tracks ordered by createdAt | SCAN tracks and temporary B-tree |
| getTrackUpdateStamps | SCAN tracks |

No index was added. Metadata matching must preserve the Kotlin normalization
fallback for non-ASCII and delimiter-containing values. The scan delete is
used for an authoritative empty scan; normal reconciliation deletes by ID.

## Storage synchronization

The saved-download scan checks MediaStore version/generation before a scan.
When generation changes, it currently loads all tracks, scans saved files,
projects all rows, and reads all update stamps in the reconciliation
transaction. Only changed rows are upserted. Artwork processing can still
visit every track. Device audio indexing is a separate staged full snapshot.
An incomplete scan must not delete rows. Incremental processing requires
per-volume generation and deletion reconciliation, permission and version
changes, and protection for concurrent downloads.

The favorites observer stops after its last UI subscriber and expires its
replay. Real-device SQL, retriever and materialization counts for a single
added track remain unmeasured. No speedup is claimed.
