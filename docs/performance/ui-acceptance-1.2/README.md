# UI acceptance 1.2 — preliminary results

Search redesign merged in PR #371, merge f7c4ca477fdd354a6f8ac5dc3a66dbe48f69b580.

Physical OUKITEL WP26, production package com.gxbriel.soundo, version 1.2 (3).
Installed release APK SHA-256 a58392a086a0c12ecd4ed3d9ebe6ec269383b9f1d4b0b82a0f4f00d2980260a2.
Release signature matched the installed package before the in-place update.

## Quick graphics measurements

Three sequential Home → Library → Home → Settings runs per intended mode.
The raw gfxinfo summaries are in [quick-gfx.json](quick-gfx.json).

| Intended mode | Jank range | P95 range |
| --- | --- | --- |
| OFF | 8.28–12.88% | 48–73 ms |
| ON | 4.95–5.24% | 44–53 ms |

Mode changes were driven by taps without independent state verification during each run. These figures are exploratory. Run order was not randomized. Search and player scenarios and FrameTimeline were not measured. No performance improvement is established by this check.

## Visual evidence

A local archive contains 30 original device PNG captures and a manifest. Some requested variants were replaced by other real states. Download cancellation, completion and alternative-source selection remain unverified. Some capture labels describe intended states and require review against the images. Full visual acceptance remains open.

Unit tests, release lint, release assembly and PR CI passed. No emulator or additional application package was installed.
