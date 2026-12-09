# SounDo — Ultimate Open Source Audit

**Аудитный срез кода:** `origin/master` `c7d858cf90f1de8a60fc7e92668e72eebf863539` (10.12.2026). **Рабочая ветка:** `research/ultimate-audit`. Дополнительно выполнены unit tests/build PR #99 и startup smoke изолированного `.benchmark` APK на API 34; измерений производительности и provider E2E нет. См. [evidence](13-BENCHMARK-EVIDENCE.md).

## Результат

Проверены 30 обязательных GitHub upstream и один дополнительный Codeberg fork: checkout SHA, ветки, лицензии и ключевые исходники. У неполных ранее существовавших каталогов сохранены исходные данные; актуальные clones созданы рядом с суффиксом `-audit`. Исходники не копировались в production.

Главные наблюдения:

1. **Download reliability остаётся главным P0.** В открытом #98 уже зафиксированы regression acceptance criteria; #99 и #100 существенно перекрываются. Не открывать дубликат и не сливать PR вслепую. Upstream-паттерны Seal/YTDLnis показывают ценность task-owned state, очереди и восстановления, но текущая работа должна продолжаться в уже открытых ветках.
2. **Сверка PR обнаружила, что исходный master-срез использовал изменяемый fallback yt-dlp и проверку только по размеру.** PR #99 уже заменяет его на фиксированную версию, опубликованный SHA-256, временную проверку и атомарную публикацию. Проверил этот PR: сборка и 181 unit test прошли; отдельный duplicate PR не нужен. Остались provider E2E fixtures/device workflow из критериев #98.
3. **Существующая база сильнее поверхностного предположения:** Media3 service/session, точный seek, сохранение очереди, Room/MediaStore reconcile, изолированный benchmark variant, Baseline Profile, waveform memory/disk cache, bounded HTTPS waveform fetch уже реализованы. Приоритет — измерить/закрыть углы, не переписывать.
4. **Проверяемые масштабные гипотезы:** DAO выдаёт целые списки треков, а `playlist_tracks` сортирует выборки по `position` без отдельного индекса; playback сохраняет отдельный progress flow, но также обновляет aggregate state из 250ms ticker. Это поводы для query-plan/trace замеров на контролируемых данных, не доказанные тормоза.
5. **Слишком крупные singleton-репозитории** (`PlayerRepository` 1,166 строк, `LibraryRepository` 1,215, `DownloadRepository` 935) — подтверждённая стоимость сопровождения и риск смешения state/orchestration. Это не само по себе доказательство ANR или дефекта; декомпозицию делать по уже тестируемым границам.
6. **Аудио/дизайн сравнение статическое.** Smoke подтвердил только запуск benchmark variant. Не ранжировать UX/производительность без сопоставимых сценариев. Визуальные решения и waveform принадлежат Ане; отчет предлагает направления, не утверждает редизайн.

## Уже открытые workstreams

Связывать доказательства с [#98](https://github.com/gxbriel-17/SounDo/issues/98), [#67](https://github.com/gxbriel-17/SounDo/issues/67), [#48](https://github.com/gxbriel-17/SounDo/issues/48), [#63](https://github.com/gxbriel-17/SounDo/issues/63), [#54](https://github.com/gxbriel-17/SounDo/issues/54), [#58](https://github.com/gxbriel-17/SounDo/issues/58), [#83](https://github.com/gxbriel-17/SounDo/issues/83), [#94](https://github.com/gxbriel-17/SounDo/issues/94), [#21–#23](https://github.com/gxbriel-17/SounDo/issues/23). Открытые PR #99/#100 перекрываются; #103 — waveform, #102 — quality-kit, #93 — library UI, #89 — tabs. Полный PR triage в [12-IMPLEMENTATION-ROADMAP](12-IMPLEMENTATION-ROADMAP.md).

## Ограничения

Выполнены unit tests, benchmark build и краткий Android startup smoke для PR #99 в изолированном worktree/package. Это не проверяло playback, provider E2E, production APK/AAB размер/R8, визуальные состояния или производительность. Полный построчный разбор всех файлов 30 upstream-проектов также не заявляется. Остальные пробелы помечены NOT INVESTIGATED / EXPERIMENT, а не представлены как пройденные.

Перейти: [manifest](01-REPOSITORY-MANIFEST.md) · [архитектура](02-ARCHITECTURE-AUDIT.md) · [матрица](11-ADOPTION-MATRIX.md) · [roadmap](12-IMPLEMENTATION-ROADMAP.md) · [evidence](13-BENCHMARK-EVIDENCE.md).
