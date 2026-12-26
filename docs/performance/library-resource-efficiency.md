# Library resource efficiency

The favorites StateFlow previously started eagerly on first access and retained its Room observer for the process lifetime. It now stops five seconds after the last UI subscriber and expires the replayed set. Existing player, download and library consumers remain supported.

## Query plan audit

SQLite EXPLAIN QUERY PLAN against the checked-in Room schema v9 in an in-memory database:

- tracks by id: SEARCH using the primary-key index.
- tracks by fileUri: SEARCH using index_tracks_fileUri.
- playlist membership: SEARCH using the covering composite primary-key index.
- all tracks ordered by createdAt: SCAN and temporary B-tree. This query intentionally returns the complete library. No migration was added without a measured benefit on the device.

Debug compilation and unit tests passed. Real-device before/after CPU, wakeups and Room query counts for the favorites subscription remain unmeasured. MediaStore generation already skips unchanged scans. Incremental changed-file processing remains a separate task.
