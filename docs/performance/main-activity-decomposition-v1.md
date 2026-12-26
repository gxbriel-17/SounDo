# MainActivity decomposition V1

## Ownership and dependencies

Before: MainActivity contained Android callbacks, navigation, feature UI, and cross-feature effects in one file. After: MainActivity owns Android lifecycle, splash, intent delivery and setContent. SoundoAppRoot owns app-level navigation, system permission and checkout bridges. Existing repositories and services retain data and long-running work.

| Area | Owner | Sources and lifecycle |
|---|---|---|
| Navigation | TabScoping, SoundoAppRoot | Saveable selected tab, tab-local lifecycle and Back handlers |
| Home and search | DownloadScreen, existing search engine | Query and result UI in download feature; repository owns search |
| Downloads and playlists | DownloadScreen, existing orchestrator | Session state in Room; UI displays and forwards actions |
| Library | LibraryScreen | Local selection, sorting, device indexing and tab-scoped collectors |
| Player | UnifiedPlayerHost and player components | Repository owns playback; progress, timer and artwork leaf collectors |
| Settings | SettingsSheet | Preferences repository and permission bridge |
| Shared UI | ui/components and ui/theme | Rendering and design tokens |

Activity -> app root -> feature UI -> existing repository/service. UI collectors are cancelled with their lifecycle. Playback and download services remain independent of Compose.

## Validation

The previous real-library baseline is in ui-v2/real-live-results.json. It was collected on the already installed benchmark package using 380 actual MediaStore audio rows. No production package was installed on the connected device. Synthetic microbenchmarks are separately labelled in ui-v2. The benchmark package was updated in place after verifying matching signing certificates and unchanged Room schema. Five additional real-library scroll windows are in ui-v2/real-architecture-results.json. Median PSS 155684 KiB, GL 8646 KiB, CPU 4683 ms per window, GC 0, deadline delta P95 -4.6 ms and P99 21.04 ms. Baseline PSS 231153 KiB, GL 9510 KiB, CPU 4661 ms, GC 0, P95 -4.4 ms and miss fraction 0.8% versus 2.5% candidate. Device state and cache warmth were not controlled, so these figures do not establish a speedup. FrameDurationCpuMs and GPU execution time were not measured. Playback and next/pause were exercised on actual audio. Raw traces remain local. No audio was copied or removed.
