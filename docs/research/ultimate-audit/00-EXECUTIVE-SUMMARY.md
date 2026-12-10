# SounDo — Ultimate Open Source Audit

**Аудитный срез кода:** `origin/master` `c7d858cf90f1de8a60fc7e92668e72eebf863539` (10.12.2026). Это исторический срез начала аудита, не текущее состояние. См. обновление реализации ниже.

## Реализация — обновление 2026-12-10

PR [#106](https://github.com/gxbriel-17/SounDo/pull/106), [#109](https://github.com/gxbriel-17/SounDo/pull/109) и [#110](https://github.com/gxbriel-17/SounDo/pull/110) влиты в `master`; актуальный merge SHA для #109 — `499263e3a1bd2cf298b6a70b3c9d450b62ae726d`. Выбранные integrity/recovery исправления из #99/#100 приняты через #109; сами #99/#100 закрыты как superseded, а не merged. На обновлённом PR branch прошли Kotlin compile, 199 unit tests, benchmark assembly и GitHub CI. Синтетический API 34 decoder test был выполнен на более раннем head и после синхронизации с master не повторялся. Разрешённые full-length SoundCloud/Hitmo/RuTube E2E fixtures пока не предоставлены, поэтому #98 остаётся открытым. Остальные предложения Adoption Matrix по-прежнему требуют экспериментов или не исследованы. См. [evidence](13-BENCHMARK-EVIDENCE.md) и [матрицу](11-ADOPTION-MATRIX.md).

## Результат

Проверены 30 обязательных GitHub upstream и один дополнительный Codeberg fork: checkout SHA, ветки, лицензии и ключевые исходники. У неполных ранее существовавших каталогов сохранены исходные данные; актуальные clones созданы рядом с суффиксом `-audit`. Исходники не копировались в production.

Главные наблюдения:

1. **Download reliability остаётся главным P0.** Конфликтующие #99/#100 сопоставлены, полезные регрессии консолидированы в [#109](https://github.com/gxbriel-17/SounDo/pull/109), оба исходных PR закрыты как superseded. #98 остаётся открытым до live E2E на одобренных fixtures для всех трёх провайдеров.
2. **Исходный master-срез использовал mutable fallback yt-dlp и проверку лишь по размеру.** В #109 закреплены версия и опубликованный SHA-256, временная проверка и атомарная публикация. Проверки объединённого кода: 189 unit tests, benchmark build, один synthetic decoder test на устройстве; реальные provider downloads пока не подтверждены.
3. **Существующая база сильнее поверхностного предположения:** Media3 service/session, точный seek, сохранение очереди, Room/MediaStore reconcile, изолированный benchmark variant, Baseline Profile, waveform memory/disk cache, bounded HTTPS waveform fetch уже реализованы. Приоритет — измерить/закрыть углы, не переписывать.
4. **Проверяемые масштабные гипотезы:** DAO выдаёт целые списки треков, а `playlist_tracks` сортирует выборки по `position` без отдельного индекса; playback сохраняет отдельный progress flow, но также обновляет aggregate state из 250ms ticker. Это поводы для query-plan/trace замеров на контролируемых данных, не доказанные тормоза.
5. **Слишком крупные singleton-репозитории** (`PlayerRepository` 1,166 строк, `LibraryRepository` 1,215, `DownloadRepository` 935) — подтверждённая стоимость сопровождения и риск смешения state/orchestration. Это не само по себе доказательство ANR или дефекта; декомпозицию делать по уже тестируемым границам.
6. **Аудио/дизайн сравнение статическое.** Smoke подтвердил только запуск benchmark variant. Не ранжировать UX/производительность без сопоставимых сценариев. Визуальные решения и waveform принадлежат Ане; отчет предлагает направления, не утверждает редизайн.

## Workstreams из исторического аудиторского среза

Существующие issues для дальнейшей работы: [#98](https://github.com/gxbriel-17/SounDo/issues/98), [#67](https://github.com/gxbriel-17/SounDo/issues/67), [#48](https://github.com/gxbriel-17/SounDo/issues/48), [#63](https://github.com/gxbriel-17/SounDo/issues/63), [#54](https://github.com/gxbriel-17/SounDo/issues/54), [#58](https://github.com/gxbriel-17/SounDo/issues/58), [#83](https://github.com/gxbriel-17/SounDo/issues/83), [#94](https://github.com/gxbriel-17/SounDo/issues/94), [#21–#23](https://github.com/gxbriel-17/SounDo/issues/23). Текущий PR triage — в [12-IMPLEMENTATION-ROADMAP](12-IMPLEMENTATION-ROADMAP.md).

## Ограничения

Для PR #109 выполнены unit tests, benchmark build, isolated package launch и один decoder instrumentation test с generated/truncated MP3. Это не проверяло реальные provider E2E, playback, production APK/AAB size/R8, visual states или performance. Полный построчный разбор всех файлов 30 upstream-проектов также не заявляется. Остальные пробелы помечены NOT INVESTIGATED / EXPERIMENT.

Перейти: [manifest](01-REPOSITORY-MANIFEST.md) · [архитектура](02-ARCHITECTURE-AUDIT.md) · [матрица](11-ADOPTION-MATRIX.md) · [roadmap](12-IMPLEMENTATION-ROADMAP.md) · [evidence](13-BENCHMARK-EVIDENCE.md).
