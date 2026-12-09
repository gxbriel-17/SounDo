# Design references

`references/db5cad5523f791c5cda40daf0ebe50ef.jpg` is the visual reference supplied by the project owner for SounDo 1.2 (issue #2).
`references/hero_home_mockup.jpg` is the approved Hero Home / Morphing Search mockup supplied by the project owner (minimalist logo header, "Найди свой звук." hero intro, pill search capsule with orange submit button, "Вставить ссылку" action, warm bottom atmospheric glow, and floating pill navigation dock).

Use it to discuss composition and atmosphere only. The approved SounDo direction, existing design system, accessibility requirements, and issue #2 remain authoritative for implementation; do not copy the reference's branding, assets, text, or platform-specific navigation.

## Design Lead and feedback loop

С 09.12.2026 временно все визуальные задачи и приёмку ведёт gxbriel-17; участие Ани не требуется. Сохранять утверждённые референсы и решения, показывать владельцу фактический результат значимых визуальных изменений, фиксировать его решение и ссылки в issue/PR или docs/design/. Не публиковать личные материалы без разрешения. Подробный процесс — AGENTS.md §3.1; прежний режим возвращается только по явному решению владельца.

## Home / Search 1.2 — motion and atmosphere

- [Morphing Search — Compose](prototypes/morphing-search-compose.md): один поисковый field, переход idle → active, существующий search pipeline.
- [Ambient Mesh Gradient](prototypes/ambient-mesh-gradient.md): Blurred Shapes Gradient, палитра, Kotlin/Compose sketch, конечный fade, опциональный drift и performance/lifecycle gate. Статичный фон по умолчанию, без per-frame Gaussian blur. Refs #9, #12, #29. Визуальная доводка — gxbriel-17 по §3.1; значения в документе стартовые, не измеренные.
