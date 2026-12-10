# SounDo — Ultimate Open Source Audit

**Аудитный срез кода:** `origin/master` `c7d858cf90f1de8a60fc7e92668e72eebf863539` (10.12.2026). **Рабочая ветка:** `research/ultimate-audit`. После аудита открыт consolidation draft PR #109 (head `3b664f5`): 189 unit tests, benchmark build и один synthetic decoder device test пройдены. Реальных SoundCloud/Hitmo/RuTube загрузок и performance measurements пока нет. См. [evidence](13-BENCHMARK-EVIDENCE.md).

## Результат

Проверены 30 обязательных GitHub upstream и один дополнительный Codeberg fork: checkout SHA, ветки, лицензии и ключевые исходники. У неполных ранее существовавших каталогов сохранены исходные данные; актуальные clones созданы рядом с суффиксом `-audit`. Исходники не копировались в production.

Главные наблюдения:

1. **Download reliability остаётся главным P0.** Конфликтующие #99/#100 сопоставлены, полезные регрессии консолидированы в [#109](https://github.com/gxbriel-17/SounDo/pull/109), оба исходных PR закрыты как superseded. #98 остаётся открытым до live E2E на одобренных fixtures для всех трёх провайдеров.
2. **Исходный master-срез использовал mutable fallback yt-dlp и проверку лишь по размеру.** В #109 закреплены версия и опубликованный SHA-256, временная проверка и атомарная публикация. Проверки объединённого кода: 189 unit tests, benchmark build, один synthetic decoder test на устройстве; реальные provider downloads пока не подтверждены.
3. **Существующая база сильнее поверхностного предположения:** Media3 service/session, точный seek, сохранение очереди, Room/MediaStore reconcile, изолированный benchmark variant, Baseline Profile, waveform memory/disk cache, bounded HTTPS waveform fetch уже реализованы. Приоритет — измерить/закрыть углы, не переписывать.
4. **Проверяемые масштабные гипотезы:** DAO выдаёт целые списки треков, а `playlist_tracks` сортирует выборки по `position` без отдельного индекса; playback сохраняет отдельный progress flow, но также обновляет aggregate state из 250ms ticker. Это поводы для query-plan/trace замеров на контролируемых данных, не доказанные тормоза.
5. **Слишком крупные singleton-репозитории** (`PlayerRepository` 1,166 строк, `LibraryRepository` 1,215, `DownloadRepository` 935) — подтверждённая стоимость сопровождения и риск смешения state/orchestration. Это не само по себе доказательство ANR или дефекта; декомпозицию делать по уже тестируемым границам.
6. **Аудио/дизайн сравнение статическое.** Smoke подтвердил только запуск benchmark variant. Не ранжировать UX/производительность без сопоставимых сценариев. Визуальные решения и waveform принадлежат Ане; отчет предлагает направления, не утверждает редизайн.

## Уже открытые workstreams

Связывать доказательства с [#98](https://github.com/gxbriel-17/SounDo/issues/98), [#67](https://github.com/gxbriel-17/SounDo/issues/67), [#48](https://github.com/gxbriel-17/SounDo/issues/48), [#63](https://github.com/gxbriel-17/SounDo/issues/63), [#54](https://github.com/gxbriel-17/SounDo/issues/54), [#58](https://github.com/gxbriel-17/SounDo/issues/58), [#83](https://github.com/gxbriel-17/SounDo/issues/83), [#94](https://github.com/gxbriel-17/SounDo/issues/94), [#21–#23](https://github.com/gxbriel-17/SounDo/issues/23). Открытый consolidation PR #109 — downloads; #103 — waveform, #102 — quality-kit, #93 — library UI, #89 — tabs. Полный PR triage в [12-IMPLEMENTATION-ROADMAP](12-IMPLEMENTATION-ROADMAP.md).

## Ограничения

Для PR #109 выполнены unit tests, benchmark build, isolated package launch и один decoder instrumentation test с generated/truncated MP3. Это не проверяло реальные provider E2E, playback, production APK/AAB size/R8, visual states или performance. Полный построчный разбор всех файлов 30 upstream-проектов также не заявляется. Остальные пробелы помечены NOT INVESTIGATED / EXPERIMENT.

Перейти: [manifest](01-REPOSITORY-MANIFEST.md) · [архитектура](02-ARCHITECTURE-AUDIT.md) · [матрица](11-ADOPTION-MATRIX.md) · [roadmap](12-IMPLEMENTATION-ROADMAP.md) · [evidence](13-BENCHMARK-EVIDENCE.md).
