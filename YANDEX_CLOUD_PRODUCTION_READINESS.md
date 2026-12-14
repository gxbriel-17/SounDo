# Yandex Cloud Production Readiness — SounDo PRO

Дата: 2026-12-14  
Репозиторий: `gxbriel-17/SounDo` (ветка PR #170 `codex/yandex-cloud-preparation`, Issue #42).

> **Статус:** Тестовый backend развёрнут и проверен. Production-переключение и `PAYMENTS_ENABLED="true"` **не выполнялись** и ожидают отдельного разрешения владельца. Действующий Cloudflare Worker (`soundo-pro-yookassa`) и Android `PRO_BACKEND_URL` не изменялись и сохранены как резерв/откат.

---

## 1. Что реализовано

- **`backend-pro-yc/`** — Node.js 22 serverless-реализация SounDo PRO API с полным сохранением логики `backend-pro-worker`:
  - `index.js` — ESM entrypoint (`export { handler } from "./src/handler.mjs"`).
  - `src/handler.mjs` — HTTP-обработчик Cloud Functions (`GET /health`, `POST /v1/orders`, `GET /v1/orders/:id`, `POST /v1/orders/:id/payment`, `POST /v1/restore`, `POST /v1/yookassa/webhook`), поддержка прямых URL Cloud Functions через `?route=...` и стандартных путей `/v1/...`.
  - `src/ydb-store.mjs` — `YdbProStore` (YDB Serverless + сериализуемые транзакции + `context.token.access_token`) и `InMemoryProStore` для детерминированных тестов.
  - `src/payment-validation.mjs` — серверная валидация суммы `99.00 RUB`, SKU `soundo_pro_lifetime`, `order_id`, `test/live`, проверка полных/частичных возвратов.
  - `src/license.mjs` — подпись RS256-лицензий (`webcrypto.subtle`).
  - `schema/0001_initial.yql` — схема YDB (`pro_orders`, `pro_payment_attempts`, `pro_active_attempts`, `pro_request_limits`).
  - `.ycignore` — исключение `node_modules/`, `test/`, `schema/`, `README.md` из пакета деплоя.
- **`tools/yandex-cloud/deploy-pro-yc.ps1`** — воспроизводимая упаковка в POSIX-ZIP (`16 773` байта / `16.77 KB`, без `node_modules/` и без Object Storage) с проверкой лимита `3.5 MB` и деплоем в Cloud Functions.

---

## 2. Что реально развёрнуто

| Ресурс | Идентификатор / Имя | Назначение / Параметры |
|---|---|---|
| Организация | `SounDo` (`bpfd50ncbvun3negfmkc`) | Выделенная организация проекта |
| Облако | `soundo-cloud` (`b1g30o5bjql2fllmjpng`) | Облако для SounDo |
| Каталог | `default` (`b1g6j0pobugr459ublfc`) | Рабочий каталог |
| Runtime SA | `soundo-pro-runtime` (`aje2g4q3bb3mkdtc9kab`) | Минимальная роль `ydb.editor` только на каталог |
| YDB Serverless | `soundo-pro-test` (`etn348c95q1gqj2v3bak`) | `grpcs://ydb.serverless.yandexcloud.net:2135`, БД `/ru-central1/b1g30o5bjql2fllmjpng/etn348c95q1gqj2v3bak`, применена `0001_initial.yql` |
| Cloud Function | `soundo-pro-yc-test` (`d4ea86sr944i5465hkto`) | `https://functions.yandexcloud.net/d4ea86sr944i5465hkto`, `allUsers`, `PAYMENTS_ENABLED=false` |

### Активная версия функции на endpoint
- **Version ID:** `d4e2rji8gqj268esqh7f` (тег `$latest`, статус `ACTIVE`)
- **Runtime / Entrypoint:** `nodejs22`, `index.handler`
- **Ресурсы:** `256 MB` RAM, timeout `15s`, `concurrency: 1`
- **Размер архива деплоя:** `16 773` байта (`16.77 KB` — в 208× меньше лимита прямой загрузки `3.5 MB`; Object Storage не требуется)
- **Размер образа:** `8 441 856` байт (~`8.05 MB`)

---

## 3. Результаты тестирования

1. **Backend unit & lifecycle tests (`backend-pro-yc`, `npm test`):** **PASS (4/4)**:
   - Полный цикл PRO: `/health`, `?route=/health`, создание заказа, ротация `accessToken`, отклонение старого токена, создание платежа (`pending` + `confirmationUrl`), идемпотентность повторного запроса, защита от поддельного webhook при `pending`, выдача и криптографическая проверка RS256-лицензии, дублирующийся webhook, `restore`, отзыв после полного возврата `99.00 RUB`.
   - Сбой ЮKassa `502` + несовпадение `paymentToken` (`409`) + повтор с тем же токеном (`canceled`).
   - Отклонение неподдерживаемых методов (`OPTIONS`/`DELETE` → `405`, без `Access-Control-Allow-Origin`), запрет повторного платежа по уже `succeeded` заказу, сохранение PRO при частичном возврате (`50.00 RUB`).
   - Rate limiting по `requestContext.identity.sourceIp` без доверия к поддельному `X-Forwarded-For`.
2. **Интеграционный тест реальной YDB Serverless (`soundo-pro-test`):** **PASS (`YDB_INTEGRATION_PASS`)**:
   - Rate limit в YDB (`5` запросов разрешено, `6`-й отклонён).
   - Создание заказа, транзакционное переиспользование `pro_active_attempts` и `idempotence_key`, привязка `payment_token_sha256`, сохранение `succeeded` и очистка `pro_active_attempts`, поиск по `payment_id`.
3. **Живой HTTPS-тест с `OUKITELS11526013` (сеть РФ, `https://functions.yandexcloud.net/d4ea86sr944i5465hkto`):** **PASS**:
   - `GET ?route=/health` → `200 {"ok":true,"checkoutEnabled":false,"runtime":"yandex-cloud-functions"}` (`525 ms`).
   - `OPTIONS` / `DELETE ?route=/v1/orders` → `405 {"error":"method_not_allowed"}`.
   - `POST ?route=/v1/orders` → `{"orderId":"2be38011-56a6-4e8a-8294-f26932b6dd54","status":"ready"}`.
   - `GET ?route=/v1/orders/{id}` → `200 {"orderId":"...","status":"ready"}`.
   - `POST ?route=/v1/orders/{id}/payment` (при `PAYMENTS_ENABLED=false`) → `503 {"error":"checkout_not_enabled"}`.
   - `POST ?route=/v1/restore` → `200 {"orderId":"...","status":"ready"}`.
4. **Android (`SounDo-perms`):** `:app:testDebugUnitTest` и `:app:assembleBenchmark` — **PASS** (`BUILD SUCCESSFUL`).
5. **GitHub Actions CI (PR #169 / #170):** `build-and-test` завершается за `2s` с `steps: []` и `log not found` (инфраструктурное/биллинговое ограничение GitHub Actions на аккаунте, до запуска шагов workflow).

---

## 4. Проверка безопасности

- **Входная авторизация и доступ:** публичный вызов `allUsers` допустим для клиентского API; `POST /v1/orders/:id/payment` и `GET /v1/orders/:id` защищены высокоэнтропийным `X-Order-Access` (сравнение SHA-256 через `crypto.timingSafeEqual`).
- **Rate limiting:** HMAC-ключ по `requestContext.identity.sourceIp` (подделанный `X-Forwarded-For` игнорируется) в таблице `pro_request_limits`.
- **CORS и методы:** разрешены только `GET` и `POST`; `OPTIONS`/`PUT`/`DELETE` возвращают `405` без `Access-Control-Allow-Origin`.
- **YooKassa webhook:** тело уведомления считается только подсказкой; статус платежа и возвраты всегда перепроверяются серверным запросом к `https://api.yookassa.ru/v3/payments/{id}` и `/v3/refunds`.
- **Ошибки и логи:** необработанные сбои возвращают только `503 {"error":"temporarily_unavailable"}`; тела запросов, токены и ключи не логируются.

---

## 5. Лимиты, фактическое потребление и прогноз расходов

- На момент отчёта платные доп. сервисы (**API Gateway**, **Lockbox**, **Object Storage**, **Cloud Logging**) **не подключены**.
- **Бесплатные ежемесячные квоты Yandex Cloud:**
  - Cloud Functions: `1 000 000` вызовов и `10 ГБ×ч` бесплатно.
  - YDB Serverless: `1 000 000` RU и `1 ГБ` хранения бесплатно.
  - Исходящий трафик: первые `100 ГБ/мес` бесплатно.
- При нагрузке `1 000–10 000` запросов/мес (100–1 000 покупателей PRO) расчётное потребление составляет `< 2%` бесплатной квоты Functions и `< 5%` бесплатной квоты YDB (`0 ₽/мес`).
- **Ограничение:** бюджетные уведомления Yandex Cloud **не останавливают ресурсы автоматически** при выходе за бесплатную квоту.

---

## 6. Что нужно для запуска YooKassa и готовность Android

### Секреты, которые необходимо добавить на функцию перед включением
- `YOOKASSA_SHOP_ID` (`1536972`)
- `YOOKASSA_SECRET_KEY` (секретный ключ магазина ЮKassa)
- `PRO_LICENSE_PRIVATE_KEY_PKCS8` и `PRO_LICENSE_KEY_ID` (те же ключи подписи, чья публичная часть уже вшита в APK в `res/raw/pro_license_public_key`)
- `PAYMENTS_ENABLED=true`
- Для теста: `YOOKASSA_EXPECT_TEST=true` (для прода: `YOOKASSA_EXPECT_TEST=false` и `MANUAL_RECEIPTS_CONFIRMED=true`)

### Готовность Android-клиента
- После PR #169 (`fb3429d`) исправлены `PaymentParameters` (исключён `YOO_MONEY` без `authCenterClientId`), восстановление `proOrder` после пересоздания Activity и обработка `checkout_not_enabled`.
- **Нюанс URL:** прямой адрес `https://functions.yandexcloud.net/<id>` не принимает подпути (`/v1/orders` → `ProxyIntegrationError`) и работает через `?route=/v1/orders`. При переключении на Yandex Cloud нужно либо:
  - добавить поддержку `?route=` в `YooKassaBackendClient.kt` (когда `PRO_BACKEND_URL` указывает на `functions.yandexcloud.net`), **либо**
  - подключить бесплатный в пределах `100 000` запросов/мес **Yandex API Gateway** с обычными путями `/v1/...` (тогда `YooKassaBackendClient.kt` менять не нужно).

---

## 7. План переключения на production и быстрого отката

### Переключение на Yandex Cloud (только после подтверждения владельца)
1. Добавить секреты `YOOKASSA_SHOP_ID`, `YOOKASSA_SECRET_KEY`, `PRO_LICENSE_PRIVATE_KEY_PKCS8`, `PRO_LICENSE_KEY_ID` и при необходимости перенести существующие записи `pro_orders` / `pro_payment_attempts` из D1 в YDB.
2. Включить `PAYMENTS_ENABLED=true` + `YOOKASSA_EXPECT_TEST=true` на тестовой версии функции и прогнать sandbox-покупку `99 ₽` + webhook + `restore`.
3. Переключить `YOOKASSA_EXPECT_TEST=false`, `MANUAL_RECEIPTS_CONFIRMED=true` (боевой режим).
4. Настроить webhook URL в кабинете ЮKassa на Yandex Cloud endpoint (`?route=/v1/yookassa/webhook` или `/v1/yookassa/webhook` через API Gateway).
5. Обновить `PRO_BACKEND_URL` в `local.properties` / CI, собрать release APK и проверить контрольную покупку `99 ₽` на `OUKITELS11526013`.

### План быстрого отката на Cloudflare
1. Cloudflare Worker `soundo-pro-yookassa`, D1 `soundo-pro` и все 8 секретов **сохранены без изменений**.
2. Для отката достаточно вернуть webhook URL в кабинете ЮKassa на Cloudflare Worker и откатить `PRO_BACKEND_URL` в сборке (или выпустить hotfix).
