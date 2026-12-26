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
Unchanged generations are skipped. When generation changes (or force is used),
MediaStore is still scanned in full to establish authoritative deletions. Room
now reads a reconciliation projection without createdAt and constructs full
TrackEntity values only for changed or new files. Artwork recovery still visits
all scanned entries and uses the existing conditional update. Incomplete scans
never delete rows, and concurrent writes remain protected by timestamps.

Host SQLite EXPLAIN on schema 16 confirms source/identity index searches,
primary-key deletion, and a SCAN for the new storage projection. No index or
schema migration was added. The projection still visits every track. Device
SQL counts, MediaMetadataRetriever calls, CPU, allocations and elapsed time
for a one-file addition are NOT MEASURED. The existing benchmark audit counts
projection rows as stampRows. Device audio indexing remains a separate staged
full snapshot.
