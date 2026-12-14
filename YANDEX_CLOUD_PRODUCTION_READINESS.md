# SounDo PRO — Yandex Cloud staging и production readiness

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
