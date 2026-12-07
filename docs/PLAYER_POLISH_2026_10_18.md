# Player usability polish — 2026-10-18

- Keep the metadata block height stable while placing the artist directly below the actual title (one or two lines). Empty reserved space stays below both labels.
- Keep one queue entry point in the lower tool row; retain the current queue position in the header.
- Reduce secondary tool decoration and padding while preserving at least 48 dp touch targets and selected states.
- Remove the generic AUDIO badge from the main player.
- Close the mini-player through PlayerRepository.stop(), which checkpoints the queue and cursor, rather than clearQueue(). Explicit queue clearing remains in the queue sheet.
- Queue move/remove controls use 48 dp targets on a separate row, preserving room for track names. Drag reordering is deferred.
- Update layout regression expectations: title and artist can move within their fixed block; playback controls must stay in place. Assert a 4 dp gap between title and artist.

Validation: debug APK and Android test APK assembled; debug and release Kotlin compilation passed; 83 JVM tests passed (0 failures/errors/skips). Full release assembly was stopped during lint after the user requested finishing immediately. Focused Android tests and phone installation were not performed for this change. Android Studio MCP connectivity was verified through initialize, tools/list, and get_project_modules (SounDo).

Update installed on OUKITELS11526013: release build completed successfully in 1m20s; APK SHA256 abcc34d522cc4f1d4526e444e73b03a52a35bdd37a7ae974912fc09a62f2974d. Fresh private before/after snapshots confirm all 12 tracks, 1 playlist, settings and existing (empty) queue preserved. Installed APK hash verified. Android instrumentation tests remain unrun.
