# UI/UX competitive audit

This is a source inventory and a set of test hypotheses, not a visual QA approval. I did not launch the reference apps or create a preview. Anya owns visual decisions and must select direction before material UI work; apply the reference → options → rendered iteration → feedback loop in root `AGENTS.md`.

| Source | Inspectable design implementation | Takeaway / decision |
|---|---|---|
| [Namida](https://github.com/namidaco/namida/tree/15ec3666193b9a3a713f3fab8036e9cfeb6f9bb5/lib) | rich player/library, artwork and queue interactions; Flutter | use only interaction concepts; **REJECT** Flutter migration. No visual copy. |
| [Metrolist](https://github.com/MetrolistGroup/Metrolist/tree/c9e4d1d197e0c33ffff55eeb96ab11e0a7dce46f) | modern player, queue, search, Kotlin/KMP Android path | **EXPERIMENT** inspect Android-specific state and gesture flow for #7/#92; avoid judging screenshot-only differences. GPL-3.0. |
| [OuterTune](https://github.com/OuterTune/OuterTune/tree/1b91406d758a95271e53c44ddfd9ce88b50a904e) | Compose player and library | **EXPERIMENT** interaction inventory; GPL-3.0. |
| [RetroMusic](https://github.com/RetroMusicPlayer/RetroMusicPlayer/tree/41af88df479c9571592327d0ccc53901f6a67b6e) | album-art themes and library | **EXPERIMENT** validate contrast/localization and cover states; GPL-3.0. |
| [Compose samples](https://github.com/android/compose-samples/tree/924e1b5587f54f1a8b48c39aee0f30c2f503f97) | sample Compose navigation and state | Apache-2.0, use API patterns only. |

## Proposed visual test list (not implementation authorization)

1. Compare Home, search partial/error/empty states, library tracks/playlists, download progress/history and mini/full player with long RU/EN strings, large font and Dark/Light/Mint.
2. Check tap targets, semantics labels, focus/seek, contrast, system bars/edge-to-edge, bottom-sheet keyboard, large screen and artwork failure placeholders.
3. Before any redesign of hero/player/navigation, have Anya choose between 1–3 concepts with tradeoffs. Candidate dimensions: atmospheric cover-led hierarchy; denser library/task-progress surface; persistent mini-player continuity. These are axes to explore, not prescriptive comps.
4. Capture actual device/preview states and ask Anya whether the iteration matches her vision; don't claim successful Visual QA until she confirms.

No TOP-10 visual changes ranked: current approved references and interaction screenshots were not supplied in this audit turn; existing `docs/design` artifacts are dated/historical unless Anya reconfirms.
