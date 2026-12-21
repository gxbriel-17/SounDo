# Android player references

Reviewed public project documentation for #201, #202, #204, #207 and #208 on 21 December 2026.

| Project | License | Relevant approach |
| --- | --- | --- |
| [Auxio](https://github.com/OxygenCobalt/Auxio) | GPL-3.0-or-later | Media3 playback, persistent playback state, SD-card-aware folder management and playlists. |
| [Retro Music Player](https://github.com/RetroMusicPlayer/RetroMusicPlayer) | GPL-3.0 | Local playback and playlist UI. Its README excludes downloading and online streaming. |
| [Music Player](https://github.com/MaxFour/Music-Player) | GPL-3.0 | Local player reference. Current maintenance and runtime performance were not verified. |
| [Gramophone](https://github.com/FoedusProgramme/Gramophone) | GPL-3.0 | Media3-based local playback and Android platform integration. |
| [PixelPlayerOSS](https://github.com/PixelPlayerHQ/PixelPlayerOSS) | GPL-3.0-or-later | Compose and Media3 local playback reference. |

Use these projects to compare architectural choices. SounDo retains its existing design, playback service and storage contracts. No source code or assets were copied. Documentation review cannot establish device performance or acceptance of SounDo playback scenarios.
