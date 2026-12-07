# GXBRIEL Android Quality Kit v3.0 — foundation / preview

Локальный комплект проверок Android, Python 3.10+ (стандартная библиотека). Для «Мяффиков» и других проектов. Без сетевых запросов, изменения APK и вызовов ADB. Исходный v2 ZIP содержал только шесть Python 3.12 `.pyc`; v3 — новая реализация по извлечённым названиям, параметрам CLI и строковым константам, не точное восстановление исходников. Старые CLI сохранены приблизительно, автоматическая совместимость старых JSON не гарантируется.

## Быстрый старт (PowerShell из корня комплекта)

```powershell
python -m unittest discover -s tests -v
python tools/android-quality/quality.py analyze 'C:/path/app.apk' --out reports/apk.json
python tools/android-quality/quality.py verify 'C:/path/app.apk' --config config/android-quality.json --pr --out reports/static.json
python tools/android-quality/quality.py compare old.apk new.apk --max-growth-bytes 1048576
python tools/android-quality/quality.py performance benchmark.json --config config/performance.example.json --baseline previous.json --out reports/performance.json
python tools/android-quality/quality.py device-plan benchmark.apk --config config/android-quality.json --approval config/approval.example.json
python tools/android-quality/quality.py evidence evidence.json
```

Для manifest/signature/zip alignment установить Android SDK command-line tools и build-tools; задать `ANDROID_HOME` или `ANDROID_SDK_ROOT`. `apkanalyzer`, `apksigner`, `zipalign` ищутся также в PATH. Без SDK соответствующие проверки не считаются успешными. `--pr` допускает неподписанную сборку; без `--pr` проверяется подпись и ожидаемый отпечаток сертификата. Существование baseline.prof не означает его установку или эффективность. ELF PT_LOAD проверяется отдельно от ZIP alignment; совместимость реального устройства с 16 КБ страницами всё равно требует испытания.

## Что реализовано

- **APK/Asset**: размер, SHA-256, категории и самые крупные ZIP-записи, дубликаты путей, опциональный потоковый поиск одинакового содержимого (`--hash-entries` только для доверенных архивов). Не удаляет ресурсы.
- **Release**: манифест, package, debuggable/testOnly, список разрешений, экспортируемые компоненты для ручного ревью, подпись, сертификат, ZIP alignment и ELF alignment, наличие baseline profile. APK only; AAB — отдельный bundletool workflow. Лимиты APK не заданы без решения владельца.
- **Device Guard**: read-only проверка плана на соответствие политике: default freeze, точный SHA APK, allowlist отдельного package и Gradle task, серийный номер, согласие владельца, непустая копия и её SHA плюс отметка о проверке восстановления. **Не является OS-level блокировкой ADB**, не удостоверяет личность владельца и не доказывает корректность сохранения. Не запускает Gradle/ADB. Нельзя считать PASS разрешением на произвольное действие.
- **Performance**: читает экспорт Macrobenchmark `benchmarks[].name`, `metrics[metric].median/runs`; заданные точные имена метрик сверяются с реальным JSON, минимум 5 числовых повторов, бюджеты и сравнение с предыдущим запуском. Сравнение требует одинакового внешнего `quality_context`: device, refresh_hz, variant, fixture, compilation, scenario_version. Контекст добавляется координатором в копию JSON; сырой отчёт хранится отдельно. Бюджеты по умолчанию пусты, пример не утверждён для проекта. Нет автоматического извлечения FPS/jank из Perfetto. Не вычисляет FPS как 1000 / CPU duration. Отрицательный frameOverrunMs допустим; процентное сравнение с нулевой/отрицательной базой не выполняется.
- **Evidence**: проверяет соответствие заявленного статуса, полного SHA коммита и хеша файла доказательства; не проверяет достоверность содержания логов.

Коды выхода: 0 — PASS (или информационный анализ), 1 — FAIL, 2 — NOT MEASURED для обязательного gate, 3 — ошибка входа/исполнения. `release_ready` намеренно NOT ASSESSED: статический PASS не равен готовности к публикации.

## Интеграция в Мяффики

1. Не заменять существующие настройки вслепую. Два файла config/android-quality.json и AndroidPort/config/android-quality.json нужно свести к одному источнику с однозначным корнем относительных путей. Пример в комплекте рассчитан на корень AndroidPort.
2. Согласовать с PR #49: точный вариант `:benchmark:connectedBenchmarkBenchmarkAndroidTest`, отдельный package `com.danda.clicker.prototype.benchmark`. Перед любым подключённым запуском проверить фактический Gradle task graph, manifest и SHA обоих APK. Текущий запрет на телефон сохраняется до подтверждения владельцем.
3. Проверить локальный build/lint/unit tests, потом сохранить логи с точным git SHA. Gradle runner пока не входит в v3.
4. После снятия запрета — isolated benchmark, синтетические early/late saves, одинаковые устройство и режим компиляции, 5+ повторов: startup, tabs, upgrades x1/MAX, achievements, shop, tap. Сначала измерить baseline, затем утвердить бюджеты; не менять экономику ради метрик.
5. В PR указывать отдельно PASS/FAIL/NOT MEASURED, ссылки на отчёты, SHA, условия измерений. Не закрывать #11 по одному статическому отчёту.

## Следующие этапы (не реализованы в этом архиве)

- Настоящий контролируемый device runner с внешним ограничением доступа к ADB, проверкой сертификатов, привязкой разрешения к конкретной операции, dry-run и аудитом; проверка и восстановление fixture через проектный адаптер.
- Save Guard: проектные тесты миграций, corruption, atomic writes, duplicate offline rewards, сохранение основного прогресса; автоматическая валидация backup по схеме.
- Perfetto trace ingestion, jank denominator, startup TTID/TTFD, RAM/GC/thermal, baseline comparison по подтверждённым JSON форматам.
- Asset dimensions, UI screenshot diff, tablet/font scale matrix, отчёты CI и профильные адаптеры Games/Fitness/Audio/Utility.
- Quality Score только после определения весов, покрытия и обязательных блокирующих gates. Не присваивать баллы за непроверенные свойства.

## Проверки комплекта

Unit tests на синтетических ZIP/XML/JSON и mocked SDK; физический телефон, реальный подписанный APK, Windows и реальный Macrobenchmark JSON не проверены в текущем окружении. Для adoption сначала проверка на реальных артефактах без подключения устройства. Не включать реальные пользовательские сохранения в GitHub и отчёты.
