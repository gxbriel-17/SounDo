# SounDo PRO — Yandex Cloud staging и production readiness

> **Актуальное состояние на 2026-12-15, 12:20 MSK.** Этот раздел обновляет исторические срезы ниже. Production не переключён, платежи не выполнялись.
> Разделы ниже фиксируют состояния, проверенные до выдачи владельцем коммерческих ключей и разрешения на Lockbox; при расхождениях актуальны сведения выше.

## Актуальный staging для контролируемой покупки

- По разрешению владельца создан Lockbox secret `soundo-pro-payment-credentials` (`e6q7djfnhmsdoornel96`), версия `e6qnolitgm851vghvmol`. В ней находятся Shop ID, коммерческий YooKassa Secret Key, закрытый ключ подписи лицензий, `kid` и отдельный staging-допуск. YooKassa Secret Key и закрытый ключ лицензий не попадали в репозиторий или APK. **Staging-допуск намеренно включён только в локальный, не публиковавшийся Debug APK**; его срок ограничен датой выше.
- Только runtime service account `soundo-pro-runtime` (`aje2g4q3bb3mkdtc9kab`) получил `lockbox.payloadViewer` на этот секрет. Пара Lockbox `PRO_LICENSE_PRIVATE_KEY_PKCS8` ↔ публичный ключ Android сверена криптографически; RSA-пара совпала.
- Read-only `GET /v3/me` с коммерческим ключом вернул HTTP 200: магазин `enabled`, `test=false`, 5 методов оплаты. `fiscalization_enabled=false`; обработка чеков выполняется вручную согласно ранее подтверждённому владельцем процессу. Ни одного запроса создания платежа к ЮKassa не отправлялось.
- В существующей Function `soundo-pro-yc-test` (`d4ea86sr944i5465hkto`) развернута версия **`d4egjqc7to1h83rsfsj6`**, `$latest`, `nodejs22`, 256 MiB, 15 секунд, runtime SA `soundo-pro-runtime`. Используется прежняя YDB `etn348c95q1gqj2v3bak`; новые облачные ресурсы не создавались.
- Функция получила все 5 секретов ссылками на версию Lockbox. `PAYMENTS_ENABLED=false` сохранён; коммерческий режим обозначен `YOOKASSA_EXPECT_TEST=false`. Для одной контролируемой проверки включён отдельный `STAGING_CHECKOUT_ENABLED`, который требует staging-заголовок из debug APK. Допуск автоматически истекает **2026-12-22 09:18 UTC**; просроченный допуск закрывается fail-closed. Обычная production/benchmark сборка не содержит staging-токен (у `benchmark` BuildConfig длина значения равна 0).
- Новый function endpoint после deployment вернул HTTP 200, `checkoutEnabled=false`, версию `d4egjqc7to1h83rsfsj6`. С физического Android `OUKITELS11526013` напрямую, без прокси: HTTP 200; DNS 30 ms, TCP 63 ms, TLS 112 ms, всего 707 ms.
- Сборка Debug APK с предоставленным мобильным SDK-ключом и staging URL прошла, приложение установлено и открыто на телефоне. Экран SounDo PRO показывает 99 ₽ и восстановление покупки. Кнопка покупки не нажималась; оплата, платежный webhook и изменение производственной конфигурации не выполнялись.
- Backend tests **11/11 PASS**; `npm run test:integration` на действующей YDB **PASS** (persistency, транзакционные повторы, конкурентный active attempt, rate limit rollover, cleanup тестовых строк); Android `testDebugUnitTest` — **UP-TO-DATE/PASS**; `assembleDebug` — **PASS**; `assembleBenchmark` — **PASS**; целевой Android instrumented-тест проверки RS256 key-id — **PASS**. Полный `connectedDebugAndroidTest` приостановился на `6/75` без сообщённых падений; прогон был остановлен, поэтому полная instrumented suite остаётся NOT VERIFIED.
- Стоимость согласованного Lockbox: примерно **19,73 ₽/месяц за одну версию** плюс операции чтения (ориентировочно 3,79 ₽ за 10 000 операций согласно тарифной оценке проекта). Расходы Function/YDB/логов по-прежнему зависят от квот и сверхлимитной тарификации.
- **Готовность:** техническая staging-покупка за 99 ₽ подготовлена для контролируемого действия владельца на этом телефоне. Фактическая оплата и её активация ещё не приняты. Production `PRO_BACKEND_URL`, Cloudflare Worker/D1 и webhook не изменялись; обычные пользователи на новую платёжную схему не переключены.
- **До публичного запуска:** на экране покупки ещё есть текст-заполнитель условий покупки и политики конфиденциальности; его нужно заменить проверенными документами и данными продавца. Отдельно следует проверить результат контролируемой оплаты/возврата и осознанно переключать webhook и production URL только после приёмки владельцем.

Срез: 2026-12-15. PR [#170](https://github.com/gxbriel-17/SounDo/pull/170), Issue [#42](https://github.com/gxbriel-17/SounDo/issues/42), код backend: commit `c1aa5fba527070bf4f060a94e7fa034f6f829048`.

## Итог

**Staging развёрнут и проверен. Production не переключён.** Текущий `$latest` `d4ep8e8jar8iun7n5c10` собран из кода commit `c1aa5fb`; Cloudflare Worker, D1, Android `PRO_BACKEND_URL` и production webhook не менялись. `PAYMENTS_ENABLED=false`; настоящих или sandbox платежей не создавали.

## Обнаруженная инфраструктура

Инвентарь через установленный `yc` проверил все облака и их каталоги текущего аккаунта:

| Облако / каталог | Ресурсы |
|---|---|
| `soundo-cloud` / `default` — cloud `b1g30o5bjql2fllmjpng`, folder `b1g6j0pobugr459ublfc` | Одна YDB `soundo-pro-test` (`etn348c95q1gqj2v3bak`), одна Function `soundo-pro-yc-test` (`d4ea86sr944i5465hkto`), 11 версий Function, 0 API Gateway, 0 Lockbox secrets |
| `cloud-drizzle-592` / `default` — cloud `b1gisrt39j0ml7jhopk7`, folder `b1gm377q21i8m4ukebi0` | 0 YDB, 0 Functions, 0 API Gateway, 0 Lockbox secrets; только SA `soundo-deployer` |

**Правильный staging — `soundo-cloud/default`.** Дублирующих Function или базы в `cloud-drizzle-592` нет. Существующие тестовые данные оставлены. YDB: Serverless, регион `ru-central1`, лимит 10 RU/s, storage limit 1 GiB, системный daily backup с TTL 7 дней.

### Function, доступ и IAM

- Endpoint: `https://functions.yandexcloud.net/d4ea86sr944i5465hkto`; вызовы публичны через IAM binding `functions.functionInvoker` для `allUsers`.
- `$latest`: `d4ep8e8jar8iun7n5c10`, создана `2026-12-14T21:01:10.273Z` (15 декабря 00:01 MSK), runtime `nodejs22`, `index.handler`, 256 MiB, timeout 15 s, concurrency 1. `X-Function-Version-Id` подтвердил эту версию на live запросах.
- Runtime SA текущей версии — `soundo-pro-function` (`ajee0u2qjgobo9f9bjd1`), с ролью `editor` на конкретной YDB. Так проверена работа через ограниченную область доступа.
- Предыдущие версии оставлены для отката; они используют `soundo-pro-runtime` (`aje2g4q3bb3mkdtc9kab`) с `ydb.editor` на folder. Две ранние версии содержат legacy env key `YDB_METADATA_CREDENTIALS`; текущая версия его не содержит.
- Логирование направлено в default log group folder `b1g6j0pobugr459ublfc`. Текущая версия содержит только `PAYMENTS_ENABLED`, `YDB_DATABASE`, `YDB_ENDPOINT`, `YK_MOBILE_TOKEN_PAYMENTS_CONFIRMED`, `YOOKASSA_EXPECT_TEST`; Lockbox refs и YooKassa/private-key secrets отсутствуют.

Созданные версии (время UTC):

| Version ID | Создана | Entrypoint / runtime SA |
|---|---:|---|
| `d4ep8e8jar8iun7n5c10` | 2026-12-14 21:01:10 | `index.handler` / `soundo-pro-function` — `$latest` |
| `d4e14unbvrgjieljgvmf` | 2026-12-14 20:56:54 | `index.handler` / `soundo-pro-runtime` |
| `d4e2rji8gqj268esqh7f` | 2026-12-14 20:01:15 | `index.handler` / `soundo-pro-runtime` |
| `d4eogluvo9rg9rverl1m` | 2026-12-14 20:00:36 | `index.handler` / `soundo-pro-runtime` |
| `d4etlldf9jvj6d4j1r06` | 2026-12-14 19:52:35 | `index.handler` / `soundo-pro-runtime` |
| `d4e4sqou2dq29sa14nob` | 2026-12-14 19:51:55 | `index.handler` / `soundo-pro-runtime` — legacy metadata key |
| `d4ele2e8fgsa3j3k8ojp` | 2026-12-14 19:50:42 | `index.handler` / `soundo-pro-runtime` — legacy metadata key |
| `d4e29g1p9vvvbn1ge6i5` | 2026-12-14 19:49:12 | `index.handler` / `soundo-pro-runtime` |
| `d4ebf9r4ttpgm3b8i0av` | 2026-12-14 19:48:29 | `index.handler` / `soundo-pro-runtime` |
| `d4efolffq312fvrfo66n` | 2026-12-14 19:47:43 | `src/handler.handler` / `soundo-pro-runtime` |
| `d4e0ivd58t508766sh4g` | 2026-12-14 19:47:03 | `src/handler.handler` / `soundo-pro-runtime` |

## CLI и авторизация

`yc.exe` найден в `C:\Users\yata\yandex-cloud\bin\yc.exe` (не включён в PATH). Активный профиль `default` указывает на `soundo-cloud/default`; Resource Manager, IAM, Functions и YDB API работают. Существующую OAuth-сессию повторно авторизовывать не пришлось; пользовательский IAM token успешно прошёл YDB SDK read/write tests. Impersonation `soundo-deployer` в отдельных попытках завершался IAM `DeadlineExceeded`, но для staging deployment он не потребовался: операция выполнена имеющимся OAuth профилем. Deployment script теперь находит `yc.exe` и отказывается продолжать при несовпадении cloud/folder.

## Миграция и настоящие YDB проверки

`0002_rate_limit_retention.yql` применялась поэтапно, без повторного `ALTER`:

1. Добавлена `expire_at Uint64 NOT NULL DEFAULT 0`.
2. Backfill исправлен на `Unwrap(CAST(window_ends_at AS Uint64)) + 900000` — обычный cast имеет optional-тип и не записывается в NOT NULL колонку.
3. Индекс `pro_limits_expiry_idx` пересоздан на `expire_at`; TTL включён на 900 секунд по миллисекундному значению.

Фактическое описание таблицы подтвердило колонку, индекс `STATUS_READY`, TTL `UNIT_MILLISECONDS/900s`. Проверены все 5 существующих rate-limit строк: у всех `expire_at = window_ends_at + 900000`, некорректных строк — 0.

Первый `npm run test:integration` реально подключился к YDB и выявил конфликт параллельных serializable transaction locks (`400040`). Добавлен ограниченный exponential backoff/retry для конфликтующих транзакций `createOrReuseActiveAttempt` и `allowRequest`; повторный интеграционный прогон **PASS**. Скрипт проверяет создание/чтение заказа, чтение через отдельный свежий driver, status update через второй driver, восемь конкурентных запросов с одним active attempt, rate limit/rollover, terminal release и cleanup собственных тестовых строк.

Live HTTPS после deployment текущего `$latest`:

- `GET /health` — 200, header `X-Function-Version-Id: d4ep8e8jar8iun7n5c10`, `checkoutEnabled=false`.
- `POST /v1/orders` — 201, заказ создан в YDB; последующий `GET /v1/orders/{id}` — 200, `ready`.
- Повторный `POST /v1/orders` с тем же recovery code — тот же order ID и новый access token; старый token отвергается.
- `POST /v1/orders/{id}/payment` — 503 `checkout_not_enabled`, без вызова YooKassa.
- Endpoint-тесты выполнены на текущей версии и на предыдущем runtime SA; production API не затрагивался.

Backend unit tests — **8/8 PASS**; `npm run test:integration` — **PASS**. Bundle — **2,824,476 bytes**, upload ZIP — **556,841 bytes**, ниже прямого лимита 3.5 MB; Object Storage не использовался. Cloudflare backend ранее проходил 8/8 и typecheck; Android unit tests и benchmark build ранее проходили, Android source в этой работе не менялся.

## YooKassa sandbox и секреты

В обоих облаках нет Lockbox secrets. В текущей версии нет Lockbox references или переменных `YOOKASSA_SHOP_ID`, `YOOKASSA_SECRET_KEY`, `PRO_LICENSE_PRIVATE_KEY_PKCS8`, `PRO_LICENSE_KEY_ID`. Sandbox payment/webhook/restore/refund поэтому **не проверены**. Реальные списания не создавались, production secret key не читался.

Безопасная инструкция, если владелец решит принять стоимость sandbox хранения:

1. В консоли выбрать cloud `soundo-cloud`, folder `default`, создать **один** Lockbox secret `soundo-pro-yc-sandbox` с отдельными sandbox-only значениями `YOOKASSA_SHOP_ID`, `YOOKASSA_SECRET_KEY`, отдельной тестовой RS256 пары `PRO_LICENSE_PRIVATE_KEY_PKCS8` и `PRO_LICENSE_KEY_ID`. Не использовать production shop secret/private key.
2. Выдать только SA `soundo-pro-function` роль `lockbox.payloadViewer` на этот secret.
3. В Cloud Functions → `soundo-pro-yc-test` → новый version → `Lockbox secrets` сопоставить перечисленные ключи с env names. Не вставлять секреты в обычные environment variables, CLI argv, shell history, GitHub или APK.
4. Для sandbox-покупки понадобится разрешённый отдельный test build с публичной частью тестовой license key. Сейчас runtime остаётся `PAYMENTS_ENABLED=false`; для платежных испытаний требуется отдельное согласование временно включить **только staging** с sandbox shop credentials.

**Стоимость Lockbox не равна 0 ₽:** официальный тариф — 0,0274 ₽ за secret-version/hour и 3,79 ₽ за 10 000 `get`; одна хранимая версия 720 часов — около **19,73 ₽/мес** плюс чтения. Один общий секрет дешевле четырёх отдельных, но всё равно нарушает строгий постоянный бюджет 0 ₽. Поэтому Lockbox и sandbox secrets не создавались. [Тариф Lockbox](https://yandex.cloud/ru/docs/lockbox/pricing), [как безопасно передать secret в Cloud Function](https://yandex.cloud/en/docs/lockbox/operations/serverless/functions).

## Фактическое потребление

Отчёт Yandex Billing для `soundo-cloud`, период 14–15 декабря UTC: начислено **0,000782612 ₽**, полностью зачтено денежным грантом; expense **0 ₽** за этот период. Это именно потребление, замаскированное грантом, а не бесплатная гарантия. Бесплатные квоты не создают hard spend cap, а публичные invocation могут начислять стоимость до rate limit приложения.

## GitHub Actions

Последний анализ run `49390857785` на SHA `c1aa5fb`: оба job имеют `steps: []`, `runner_name` пуст, runner не был выделен. Annotation GitHub сообщает: **“The job was not started because recent account payments have failed or your spending limit needs to be increased.”** Значит причина установлена: account billing/spending limit; CI не исполнялся и остаётся **FAIL/BLOCKED**, локальные PASS его не заменяют. Repo Actions API показывает `enabled=true`, `allowed_actions=all`; workflow active, trigger — `pull_request` в `master`, permissions `contents: read`. Никакие billing/payment settings не менялись.

## Дальше / production gate

- PR #170 остаётся открытым; Issue #42 не закрывать.
- Возобновить GitHub Actions можно только после исправления account billing/spending limit владельцем. После этого дождаться зелёных двух jobs.
- Sandbox gate остаётся заблокирован отсутствием sandbox реквизитов и стоимостью Lockbox; требуется решение владельца о нулевом бюджете/платном хранении и о разрешении staging-only payments. Пока `PAYMENTS_ENABLED=false`.
- До production нужны отдельные production secrets, окончательная проверка безопасности, миграция/план переноса пользовательских лицензий, российский Android acceptance и отдельное разрешение на переключение URL/webhook. Cloudflare Worker/D1 остаются нетронутым rollback.

## Дополнительная проверка 15 декабря 2026

### Состояние Cloudflare production и совместимость D1 → YDB

Read-only проверка Cloudflare подтвердила действующий Worker `soundo-pro-yookassa` с production D1 binding `DB` и KV binding `LICENSES_KV`. Значения secret bindings не считывались. Из D1 прочитаны только схема и агрегаты:

- `pro_orders`: 3 строки, все `ready`;
- `pro_payment_attempts`: 0 строк;
- `pro_request_limits`: 1 строка;
- связанный `LICENSES_KV`: 0 ключей.

На момент проверки в D1 нет завершённых покупок или платёжных попыток. Это снимает необходимость переноса существующих оплаченных лицензий в текущем состоянии, но production D1 не менялась и остаётся резервным источником. Три `ready` order нельзя удалять: их recovery/access hashes и идентификаторы можно перенести без изменения формата.

Совместимость полей: D1 `TEXT`/`INTEGER` сопоставляются YDB `Utf8`/`Int64`; D1 `is_test INTEGER` — YDB nullable `Bool`; nullable payment fields сохраняются nullable. Уникальные индексы recovery hash, idempotence key и payment ID сохранены. D1 partial unique index активной попытки переносится в YDB `pro_active_attempts` (по одной записи на `order_id` для `creating`/`pending`). При переносе `pro_request_limits` вычисляется `expire_at = window_ends_at + 900000 ms`; истёкшие окна безопасно пропускаются, новая таблица не импортирует rate-limit bucket от старого backend. Нужен отдельный read-only export, проверка counts/checksums на staging и остановка записи в старую базу только в согласованное окно переключения. Production экспорт/импорт пока не выполнялся.

### Исправления и проверки этого коммита

- Backend теперь запрашивает до 100 возвратов ЮKassa. Если список всё ещё имеет `next_cursor`, проверка завершится fail-closed, без выдачи лицензии: ранее первая страница могла скрыть сумму нескольких возвратов. Добавлен regression test.
- Android Lint обнаружил неверную API-level guard для `NotificationManager.getNotificationChannel()` на minSdk 24. Добавлена проверка реального SDK и аргумента test seam.
- `backend-pro-yc`: unit tests **9/9 PASS**; реальный `npm run test:integration` на существующей staging YDB **PASS** (персистентность, конкурентная идемпотентность, rate-limit rollover, terminal release).
- `backend-pro-worker`: unit tests **8/8 PASS**; `npm run typecheck` **PASS**.
- Gradle `testDebugUnitTest` и `lintDebug` прошли после исправления API guard; продолжается комплексная сборка `assembleDebug`, `assembleRelease`, `assembleBenchmark`.
- Свежий GitHub Actions run `49393391571` заблокирован до выделения runner. Аннотация обоих jobs прямо указывает на неуспешные платежи аккаунта или достигнутый spending limit; GitHub Actions CI не выполнялся.

### Credential и платежный статус

В доступном runtime нет `YOOKASSA_SECRET_KEY` в environment, репозиторий GitHub не содержит Actions secrets, а в локальном `local.properties` основного checkout найден ShopID/client key, но **Secret Key отсутствует**. Сами значения не выводились. В Yandex Function secret bindings пока не настроены; Lockbox в cloud отсутствует. Поэтому безопасный запрос к API ЮKassa даже для проверки аутентификации выполнить нельзя. Production-секрет у владельца повторно не запрашивается. Платежи выключены и не создавались.

В локальном checkout настроен release signing keystore; его значения не читались и не копировались в worktree. Текущая сборка PR checkout поэтому может подтвердить compilation/package, но подпись сертификатом RuStore нужно проверять отдельно без переноса signing material. Ни один APK пока не передавался пользователю или в магазин.

### Экономическая модель и порог расходов

Бесплатные квоты сбрасываются ежемесячно, а сверх них включается PAYG; автоматического жёсткого cap на расходы у этой архитектуры нет. Для расчётной иллюстрации принято **6 HTTP вызовов на активного пользователя в месяц**, 256 MiB на Function, среднее время обработки 200 ms, и **15 RU на один вызов**. Время и RU на запрос не являются измеренным production workload и должны быть заменены после пилотной телеметрии.

| MAU | Function invocations | Function GB×hour | YDB RU (модель) | Примерный расход по известным квотам |
|---:|---:|---:|---:|---|
| 100 | 600 | 0.009 | 9 тыс. | 0 ₽ в пределах указанных квот* |
| 1 000 | 6 тыс. | 0.085 | 90 тыс. | 0 ₽ в пределах указанных квот* |
| 10 000 | 60 тыс. | 0.853 | 0.9 млн | 0 ₽ в пределах указанных квот* |
| 100 000 | 600 тыс. | 8.533 | 9 млн | около 197.12 ₽ за превышение 8 млн YDB RU* |

\* При условии хранения менее 1 GB, Cloud Logging менее 5 GB ingest/1 GB storage, исходящего трафика менее 100 GB, без платных Lockbox и без злоупотребления публичным endpoint. Расчёт 100k: `(9m − 1m free RU) × 24.64 ₽ / 1m RU`. При сценарии 30 вызовов на пользователя и 100k MAU получается 3m Function calls и 42.67 GB×hour; только Function сверх квот — примерно 249.62 ₽ (32.67 GB×hour × 6.48 ₽ + 2m calls × 18.97 ₽/1m), плюс YDB, storage, logs и network. Следовательно, 0 ₽ нельзя гарантировать при росте/атаке.

Lockbox: одна версия одного секрета стоит примерно **19.73 ₽/месяц** (720 × 0.0274 ₽) плюс 3.79 ₽ за каждые 10,000 операций get; при strict 0 ₽ не подходит. Публичный Worker/Function должен оставаться с отключённым checkout до отдельного решения по secret storage и переменной PAYG стоимости.

Официальные источники тарифов на дату этой проверки: [Cloud Functions](https://yandex.cloud/ru/docs/functions/pricing), [Serverless YDB](https://yandex.cloud/ru/docs/ydb/pricing/serverless), [ежемесячные free-tier объёмы](https://yandex.cloud/ru/docs/billing/concepts/serverless-free-tier), [Lockbox](https://yandex.cloud/ru/docs/lockbox/pricing).

## Актуальные blockers перед production

1. Нет доступного YooKassa Secret Key и безопасной zero-cost серверной secret store; живую merchant-аутентификацию и sandbox/production платежи проверить нельзя.
2. Текущий YDB runtime SA имеет `ydb.editor` на конкретной БД. Область ограничена одной БД, но роль включает изменение схемы/управление БД; на площадке нет очевидной встроенной data-only роли для данного API. Зафиксировать как остаточный IAM риск до продакшна.
3. Нет подписанного APK на проверенном release сертификате из текущей PR worktree. Signing secrets не копировались.
4. Публичный PAYG endpoint не имеет финансового hard cap; free quota не даёт строгой гарантии 0 ₽.
5. Cloudflare production остаётся доступным rollback. Его 3 `ready` записи не были скопированы/удалены и production URL/webhook не менялись.

## Проверка candidate `5e3fb399ba4da56229983ba995b24011ae6057d0` — 15 декабря 2026

### Staging deployment и HTTPS

- После push развернута новая версия существующей Function `soundo-pro-yc-test`, без создания ресурсов: version `d4ee62o1v4pmek6e0nnq`, runtime `nodejs22`, 256 MiB, timeout 15 s, runtime SA `soundo-pro-runtime` (`aje2g4q3bb3mkdtc9kab`). Тег `$latest` подтверждён через CLI; Function использует environment только для YDB endpoint/database и флагов test-mode/checkout. `PAYMENTS_ENABLED=false`; production secrets не добавлялись.
- ZIP backend bundle — **553 602 bytes**, direct-upload limit 3.5 MB соблюдён.
- На `OUKITELS11526013` (Android 14 / API 34) проверен прямой HTTPS из Android shell через `curl --noproxy '*'`: `/health` вернул `200`, `checkoutEnabled=false`. Затем с телефона проверены создание заказа, чтение `ready`, restore, повторное создание по recovery code (тот же order ID) и payment endpoint (`503 checkout_not_enabled`). Тестовый заказ и связанные записи удалены из staging YDB после smoke. Ни один запрос не создавал платеж в YooKassa.

### Android и release APK

- На телефоне `OUKITELS11526013` отсутствовавший ранее пакет `com.gxbriel.soundo` установлен из текущего Debug APK; приложение открылось без AndroidRuntime fatal exception. На реальном экране PRO показаны цена 99 ₽ и восстановление покупки. Покупка не запускалась; UI тест не является приёмкой платежа.
- `testDebugUnitTest`, `lintDebug`, `assembleDebug` — **PASS**. `assembleBenchmark` после временной ошибки packaging повторно завершился **PASS**. `assembleRelease` — **PASS** с локальной release signing config; секреты подписи передавались Gradle только через временные process environment variables и сразу удалены.
- Release APK: подпись `apksigner verify` — **PASS**; 16 KB zip alignment — **PASS**; сканирование распакованных APK entries не обнаружило marker-строк приватного YooKassa/лицензионного ключа. APK SHA-256 `D7A11A458740A9CEA557C6577BC358EA222FC6B0086641A8764BBEAA9182F23A` (168 741 666 bytes). APK не публиковался и не передавался в RuStore.

### CI и оставшиеся условия

- Для `5e3fb39` GitHub Actions run `49496920345` завершился до запуска обоих jobs (`steps: []`, runner не выдан). Проверка annotations сообщила: “The job was not started because recent account payments have failed or your spending limit needs to be increased.” Это проблема billing/spending limit GitHub, а не результат локальных проверок; workflow и billing не менялись.
- YooKassa Secret Key не найден ни в доступном environment, ни в локальной конфигурации проекта, ни среди GitHub Actions secrets; Cloud Lockbox отсутствует. Коммерческую аутентификацию, sandbox/payment/webhook и реальный возврат подтвердить нельзя. `PAYMENTS_ENABLED` остаётся `false`, production Android URL/webhook и Cloudflare production не менялись.
- Поэтому backend staging технически развернут и проходит прямой Android smoke, но коммерческая покупка и весь production acceptance **не готовы**. Остаются секрет для серверной аутентификации (или одобренное платное хранение), сверка стоимости/порогов, sandbox-проверки без реальных списаний, повторное выполнение CI после восстановления GitHub billing и отдельное разрешение на production switch.
