# GXBRIEL Android Quality Kit V5.0 — start here
Read AGENTS.md and docs/EXECUTION.md first. V5 removes per-run approval, backup, and APK-hash authorization gates for routine, non-destructive SounDo QA on owner-provided authorized devices; record the APK SHA as evidence, not permission. Follow the project's exact-serial and isolated-package requirements, preserve production data, and honor any explicit owner freeze. Keep device serials and personal data out of GitHub. The local build wrapper remains local-only. Historical V4 results are not V5 validation.

# GXBRIEL Android Quality Kit V5.0 — Engineering & Performance Suite

Универсальный набор для Android-приложений и игр. V5 сохраняет CLI и схему отчётов V4, а также V3 wrappers. Python 3.10+; основное ядро — стандартная библиотека. Для screenshot и форматов изображений кроме PNG — опциональный Pillow. Для APK/AAB и трасс — Android SDK/bundletool/Perfetto, устанавливаются отдельно. Kit не выполняет ADB-команды и не является границей авторизации; обычные неразрушающие device QA разрешены проектными инструкциями.

## Начать здесь

Из корня архива (Windows PowerShell или Linux):

```powershell
python tools/android-quality/quality4.py --help
python tools/android-quality/quality4.py source C:/project --out reports/source.json
python tools/android-quality/quality4.py analyze C:/project/app.apk --hash-entries --out reports/apk.json
python tools/android-quality/quality4.py verify C:/project/app.apk --config config/android-quality.json --pr --out reports/verify.json
```

Скопировать kit в инструменты проекта (или держать отдельно), выбрать `config/profiles/*.json`, настроить один конфиг с правильным рабочим корнем, package/cert/variant, реальные задачи и бюджеты. `android-quality.json` — исходный шаблон Мяффиков с разрешённым routine QA. `thresholds.demo.json` — демонстрация, не принятые лимиты. Бюджеты должны быть утверждены после baseline. Все команды `--help`; старые V3 `quality.py` и wrapper scripts сохранены. Отчёты JSON (schema 4). Exit 0 = PASS или информационный анализ, 1 = FAIL, 2 = NOT MEASURED, 3 = ошибка входа/исполнения. **Непроверенный обязательный gate не PASS.**

## Команды

| Команда | Реальная функциональность | Зависимости / ограничения |
|---|---|---|
| `analyze APK` | SHA, ZIP paths, категории, крупные файлы, hash duplicates | `--hash-entries` для доверенных архивов |
| `compare BEFORE AFTER` | рост APK, категории | эквивалентные варианты |
| `manifest APK` | package, flags, permissions, components | apkanalyzer; `--xml` для merged manifest |
| `manifest-policy APK` | конфиг permissions/exports/cleartext/targetSDK | SDK или XML, не security pentest |
| `profiles APK` | упакованный baseline.prof | не подтверждает установку/эффект |
| `verify APK` | подпись, сертификат, ZIP + ELF 16 KB, size, manifest | Android SDK; `--pr` не финальная проверка |
| `bundle AAB` | bundletool validate + ZIP анализ | bundletool / `--bundletool-jar` |
| `device-plan APK` | frozen-by-default config, isolated package, task allowlist, and project-required approval bound to APK SHA/serial | advisory; no ADB execution |
| `performance JSON` | Macrobenchmark budgets + relative/absolute regressions | raw aggregate JSON + context |
| `frames CSV` | jank, P95/P99, overrun, presentation interval FPS | normalized unique app frames, не raw Perfetto |
| `perfetto-export TRACE` | экспорт raw FrameTimeline rows selected process | external trace_processor_shell; ручная нормализация |
| `series CSV` | PSS/RSS/heap/GPU/CPU/thermal/power/GC/network/audio | normalized time samples; не сбор с телефона |
| `source ROOT` | места возможных hot paths и build risks | regex эвристика, всегда review needed |
| `assets ROOT` | дубликаты, размеры, RGBA estimates | PNG headers; Pillow optional |
| `screenshot BEFORE AFTER` | процент изменённых RGB pixels | Pillow; одинаковый viewport/fixture |
| `save JSON` | размер, JSON validity, duplicate keys, schema fields | project rules, не реальный restore |
| `test-reports XML ...` | JUnit tests, skips, Android lint errors | свежие XML exact SHA |
| `build ROOT` | dry plan, allowlist, git identity, opt-in offline Gradle + hashed log | доверенный wrapper, не sandbox, отключить devices |
| `config-audit JSON ...` | рассинхронизация конфигураций, unsafe release benchmark task | не анализ Gradle task graph |
| `dependencies REPORT` | heuristic dependency tree/unresolved versions | не CVE/SBOM scanner |
| `evidence JSON` | commit SHA + evidence hash checks | не проверяет достоверность содержания |
| `gfxinfo TXT` | PROFILEDATA completion timing, deadlines | offline rolling buffer; not presentation FPS |
| `logcat TXT` | fatal/ANR/OOM/StrictMode/underrun/thermal clues | regex counts, not rates, scoped capture review |
| `latency CSV` | measured event latency distributions by scenario | explicit input-to-present or other measured timing |
| `report-compare OLD NEW` | absolute/relative normalized metric deltas | exact complete operator-supplied context |
| `report-html JSON ...` | standalone human-readable HTML report | escaped data, no network/JS |
| `aggregate JSON ...` | обязательные gates, отсутствие = NOT MEASURED | не даёт разрешения на release |

## Примеры

```powershell
python tools/android-quality/quality4.py frames examples/frames.csv --config config/thresholds.demo.json
python tools/android-quality/quality4.py series examples/series.csv --config config/thresholds.demo.json
python tools/android-quality/quality4.py save examples/save.synthetic.json --config config/thresholds.demo.json
python tools/android-quality/quality4.py performance examples/benchmark.synthetic.json --config config/performance.example.json
python tools/android-quality/quality4.py perfetto-export captured.perfetto-trace --package com.example.game.benchmark --csv reports/raw-frames.csv
python tools/android-quality/quality4.py performance new.json --baseline old.json --config config/performance.example.json --out reports/performance.json
python tools/android-quality/quality4.py test-reports TEST-example.xml lint-results.xml --config config/android-quality.json
python tools/android-quality/quality4.py build C:/project/AndroidPort --config config/android-quality.json
python tools/android-quality/quality4.py config-audit C:/project/config/android-quality.json C:/project/AndroidPort/config/android-quality.json
python tools/android-quality/quality4.py device-plan benchmark.apk --config config/soundo-quality.json --serial "<exact-serial>"
python tools/android-quality/quality4.py aggregate reports/verify.json reports/performance.json --config config/android-quality.json
```

Demo frames/series намеренно слишком короткие для реального PASS. For offline Gradle opt-in `--execute-trusted-local --logs C:/outside-project/quality-logs`, только доверенные build scripts, clean commit, установленный JDK/SDK и Gradle cache. Gradle произвольный код, kit **не sandbox**. Windows wrapper проверять локально. Не запускать connected task из этого инструмента; запускайте проектную Gradle connected-задачу после проверки выбора устройства и изолированного test package. Не сохранять отчёты с секретами в GitHub; логи Gradle могут содержать локальные пути/данные.

Дополнительные команды: `gfxinfo examples/gfxinfo.synthetic.txt --config config/thresholds.demo.json`, `logcat examples/logcat.synthetic.txt --config config/thresholds.demo.json`, `latency examples/latency.synthetic.csv --config config/thresholds.demo.json`. Все примеры синтетические. Для `frames`, `series`, `gfxinfo`, `latency` и других offline анализов можно приложить `--context config/context.example.json` (заменить на реальные условия); затем `report-compare old.json new.json --config config/regression.example.json`. HTML: `report-html reports/verify.json reports/performance.json --html reports/summary.html`.

## Форматы измерений

- Frames CSV: `frame_id,duration_ms,overrun_ms,jank,presented,present_ms`. Один уникальный frame_id на выбранном app surface, одинаковое окно наблюдения, duration/overrun в ms, jank true/false/пусто, presented true/false/пусто; present_ms только подтверждённый timestamp. Не превращать `actual_frame_timeline_slice.dur` в GPU CPU duration и не считать все present_type/jank_type строки без понимания семантики. Perfetto-export сохраняет raw CSV, не подставляет timestamps или jank автоматически. Нормализация зависит от версии trace schema и выбранного layer. FPS estimate = (N−1)/span по уникальным present timestamps, не 1000/CPU time; пропуски меток = неизвестный jank rate.
- Series CSV: `time_s,pss_mb,rss_mb,java_heap_mb,native_heap_mb,gpu_mb,cpu_percent,thermal_status,power_mw,gc_pause_ms,network_rx_bytes,network_tx_bytes,battery_percent,audio_underruns`. Только time_s обязателен, остальные — измеренные поля. Возвращает max/p95/delta/slope_per_min; endpoint slope не доказательство memory leak. Не объединять cumulative counters с instantaneous metrics. Сбор отдельно через профилировщик/адаптер на разрешённом устройстве.
- Macrobenchmark JSON: `benchmarks[].name`, `metrics[exactName].median/runs`; exact exported metric names. `quality_context`: device, refresh_hz, variant, fixture, compilation, scenario_version. Хранить raw отдельно. Абсолютный delta применим к отрицательному overrun; percent только при положительном baseline. Не сравнивать разные контексты. Примеры — synthetic, реальные exports ещё не валидированы. Не автоматически подставлять summary-перцентиль из медианы повторов.
- Save JSON: `save_rules` с dotted keys, type, min/allowed; не содержит значений в отчёте. Синтетический fixture только. Для actual backup обязательна project-level schema/recovery verification и отдельное разрешение.
- Gfxinfo: сырая секция PROFILEDATA из уже сохранённого вывода, один window/table, Flags=0, IntendedVsync и FrameCompleted ns, FrameDeadline при наличии. Rolling buffer, не полный FPS. Logcat: ранее сохранённый и отфильтрованный capture, счётчик совпадений, номера строк; не доказательство отсутствия ошибок. Latency: `event_id,scenario,latency_ms`, уникальный event ID, один чётко определённый timing per scenario.
- Reports: module, gate, findings, hash when supported. Aggregate не удостоверяет происхождение каждого отчёта, `release_ready` = NOT ASSESSED. Evidence SHA checks — consistency, не доверенная подпись. Перед релизом проверять связь raw artifacts, exact commit, variant и устройство вручную/CI.

## Инженерный стандарт

- [ENGINEERING-PLAYBOOK](docs/ENGINEERING-PLAYBOOK.md): полный практический маршрут по Compose, Views, Kotlin, native engines, GPU/CPU, RAM, GC, startup, батарее, I/O, сохранениям, безопасности, 16 KB, релизу и тестовой матрице.
- [SOURCES](docs/SOURCES.md): официальные источники Android/Perfetto.
- [AGENTS.md](AGENTS.md): инструкция для ИИ-агентов.
- `templates/android`: примеры trace integration, benchmark/Baseline Profiles, instrumentation. Это **шаблоны, не готовый Android SDK**; требуют адаптации/компиляции в конкретном проекте.
- `templates/ci/quality-kit.yml`: пример GitHub Actions для self-tests, не автоматический deploy или hardware benchmark.
- `docs/V3-REFERENCE.md`: историческая документация V3, не текущие инструкции.

## Проверено / не проверено

В архиве нет каталога `tests/`; `V4-HISTORICAL-TEST-RESULTS.txt` относится только к V4 и не подтверждает V5. Специфические тесты V5, реальные Android сборки, SDK tool validation на подписанном APK, Perfetto execution и device runs не подтверждены. V5 не является доказательством производительности приложений. Не включает автоматический GPU optimizer, runtime leak detector, CVE scanner, полноценный recovery runner, сбор с ADB или переписывание Kotlin/NDK. Не существует универсального автооптимизатора всех Android проектов; конкретные fixes делаются по профилям и тестам. Интеграция в GitHub не выполнена автоматически.
