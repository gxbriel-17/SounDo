# SounDo — Ultimate Open Source Audit

**Аудитный срез:** `origin/master` `c7d858cf90f1de8a60fc7e92668e72eebf863539` (10.12.2026). **Рабочая ветка:** `research/ultimate-audit`. **Метод:** локальные shallow clones, чтение исходников, статическая сверка SounDo; метрики устройств не измерялись.

## Результат

Проверены 30 обязательных GitHub upstream и один дополнительный Codeberg fork: checkout SHA, ветки, лицензии и ключевые исходники. У неполных ранее существовавших каталогов сохранены исходные данные; актуальные clones созданы рядом с суффиксом `-audit`. Исходники не копировались в production.

Главные наблюдения:

1. **Download reliability остаётся главным P0.** В открытом #98 уже зафиксированы regression acceptance criteria; #99 и #100 существенно перекрываются. Не открывать дубликат и не сливать PR вслепую. Upstream-паттерны Seal/YTDLnis показывают ценность task-owned state, очереди и восстановления, но текущая работа должна продолжаться в уже открытых ветках.
2. **Сборка скачивает исполняемый yt-dlp при Gradle lifecycle** (`app/build.gradle.kts:243–286`) и fallback указывает на изменяемый `releases/latest/download/yt-dlp`; проверяется только размер. Это риск невоспроизводимости и provenance, не доказательство компрометации. Предлагается отдельная задача: pin SHA-256 и источник, проверять атомарно до использования; запретить молчаливый mutable fallback.
3. **Существующая база сильнее поверхностного предположения:** Media3 service/session, точный seek, сохранение очереди, Room/MediaStore reconcile, изолированный benchmark variant, Baseline Profile, waveform memory/disk cache, bounded HTTPS waveform fetch уже реализованы. Приоритет — измерить/закрыть углы, не переписывать.
4. **Слишком крупные singleton-репозитории** (`PlayerRepository` 1,166 строк, `LibraryRepository` 1,215, `DownloadRepository` 935) — подтверждённая стоимость сопровождения и риск смешения state/orchestration. Это не само по себе доказательство ANR или дефекта; декомпозицию делать по уже тестируемым границам.
5. **Аудио/дизайн сравнение статическое.** Нельзя ранжировать UX или производительность без запуска на сопоставимых сценариях. Визуальные решения и waveform принадлежат Ане; отчет предлагает направления, не утверждает редизайн.

## Уже открытые workstreams

Связывать доказательства с [#98](https://github.com/gxbriel-17/SounDo/issues/98), [#67](https://github.com/gxbriel-17/SounDo/issues/67), [#48](https://github.com/gxbriel-17/SounDo/issues/48), [#63](https://github.com/gxbriel-17/SounDo/issues/63), [#54](https://github.com/gxbriel-17/SounDo/issues/54), [#58](https://github.com/gxbriel-17/SounDo/issues/58), [#83](https://github.com/gxbriel-17/SounDo/issues/83), [#94](https://github.com/gxbriel-17/SounDo/issues/94), [#21–#23](https://github.com/gxbriel-17/SounDo/issues/23). Открытые PR #99/#100 перекрываются; #103 — waveform, #102 — quality-kit, #93 — library UI, #89 — tabs. Полный PR triage в [12-IMPLEMENTATION-ROADMAP](12-IMPLEMENTATION-ROADMAP.md).

## Ограничения

Не были выполнены сборка, unit/instrumentation, сетевые загрузки, Android device run, Perfetto/Macrobenchmark, APK/R8 анализ, визуальное сравнение приложений и полный line-by-line разбор всех 30 проектов. Причины: безопасный аудит не должен инициировать build-time загрузку бинарника и live скачивания без fixture; device/macrobenchmark требует контрольного сценария и сопоставимого baseline. Эти пункты явно помечены NOT INVESTIGATED / EXPERIMENT, а не представлены как пройденные.

Перейти: [manifest](01-REPOSITORY-MANIFEST.md) · [архитектура](02-ARCHITECTURE-AUDIT.md) · [матрица](11-ADOPTION-MATRIX.md) · [roadmap](12-IMPLEMENTATION-ROADMAP.md) · [evidence](13-BENCHMARK-EVIDENCE.md).
