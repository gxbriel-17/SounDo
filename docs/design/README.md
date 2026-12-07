# Design references

`references/db5cad5523f791c5cda40daf0ebe50ef.jpg` is the visual reference supplied by the project owner for SounDo 1.2 (issue #2).
`references/hero_home_mockup.jpg` is the approved Hero Home / Morphing Search mockup supplied by the project owner (minimalist logo header, "Найди свой звук." hero intro, pill search capsule with orange submit button, "Вставить ссылку" action, warm bottom atmospheric glow, and floating pill navigation dock).

Use it to discuss composition and atmosphere only. The approved SounDo direction, existing design system, accessibility requirements, and issue #2 remain authoritative for implementation; do not copy the reference's branding, assets, text, or platform-specific navigation.

## Design Lead and feedback loop

Аня (@armora-alebarda) самостоятельно утверждает визуальное направление и вправе добавлять собственные референсы. Референс владельца — отправная точка, а не обязательный шаблон. Агент перед новой задачей просит Аню прислать свои референсы, после каждой значимой визуальной итерации показывает фактический результат и спрашивает, устраивает ли он её, затем дорабатывает до явного подтверждения. Новые материалы сохранять здесь с пояснением, какие визуальные принципы используются, при наличии разрешения на хранение/публикацию. Согласованные макеты и решения фиксировать в issue/PR или docs/design/. Отдельное эстетическое approval gxbriel-17 не требуется; технические ограничения, проверки и релизный gate сохраняются. Полный процесс: [AGENTS.md §3.1](../../AGENTS.md).

## Home / Search 1.2 — motion and atmosphere

- [Morphing Search — Compose](prototypes/morphing-search-compose.md): один поисковый field, переход idle → active, существующий search pipeline.
- [Ambient Mesh Gradient](prototypes/ambient-mesh-gradient.md): Blurred Shapes Gradient, палитра, Kotlin/Compose sketch, конечный fade, опциональный drift и performance/lifecycle gate. Статичный фон по умолчанию, без per-frame Gaussian blur. Refs #9, #12, #29. Визуальная доводка — Аня по §3.1; значения в документе стартовые, не измеренные.
