# Waveform 1.2 — approved direction

**Historical decision:** armora-alebarda approved variant 01, separate bars, on 2026-12-07. Since 2026-12-10, gxbriel-17 owns all waveform work; his agents may implement and visually validate changes under current AGENTS.md §3.1 without Anya's approval. The waveform uses the orange played section, a muted unplayed section, a restrained mirrored reflection, and a visible position cursor.

## Reference data and preview

- Track: Flume — “Say It (feat. Tove Lo)”.
- Source: public SoundCloud waveform JSON at `https://wave.sndcdn.com/xxySuwKTiCk4_m.json`.
- The source contains 1,800 real samples. `WaveformData` normalizes them and max-preserving-downsamples them to 144 bars.
- The debug preview reads the checked-in waveform fixture from app assets; it does not fetch network data and does not include track audio.
- The gradient artwork block is a layout placeholder. It is not track artwork.
- Preview state: dark theme, 48% progress, 4:22 duration. Light, Mint, edge cases, and small-screen snapshots remain to be reviewed before closing the visual issue.

![Dark player waveform preview on emulator](previews/waveform-flume-say-it-dark.png)

## Renderer measurements

- Separate bars occupy 48% of each sample slot, leaving visible gaps.
- Main peaks use up to 66% of the 48 dp seek target height; a 12% minimum keeps quiet samples legible.
- Reflection is 25% of each bar height at 16% opacity.
- Cursor is 1 dp wide with a 2.5 dp marker.
- Played, unplayed, cursor, and surface colors come from `SoundoColors`, preserving Dark, Light, and Mint theme tokens.
- The hit region is 48 dp; no bars are drawn when peaks are absent and the existing slider remains the fallback.

## Performance constraints

- Canvas receives an immutable, normalized peak snapshot and progress state only. It never reads audio, files, or network.
- `drawWithCache` builds bar geometry when the peak identity or drawing size changes. Playback progress updates only the draw phase.
- Local peaks are decoded on a dedicated, low-priority background thread. Work is cancellable on track changes, serialized to one decoder, defaults to 144 bars (24–256 supported), and stops after 120 seconds or for tracks longer than 3 hours. The compact profiles live in a process-only LRU capped at 64 entries.
- The player starts without waiting for analysis. On first use, the ordinary seekbar remains until local peaks are ready; later opens in the same process read the cached profile. Peaks are not persisted to disk.
- No device p95/frame-overrun benchmark has been run yet. The design and architecture avoid main-thread decoding, but a “no jank” claim still requires the performance gate in #22/#23.

## Implementation boundary

The saved audio file remains the source of truth for playback. For local `content://` and `file://` tracks, the app may decode a local peak profile in the background. SoundCloud peak data and the ordinary seekbar remain fallbacks when local decoding is unavailable. Only the normalized peak array is cached; decoded audio is not copied into waveform storage.
