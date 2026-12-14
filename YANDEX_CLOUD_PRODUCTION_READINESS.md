# SounDo PRO — Yandex Cloud production readiness

Дата проверки: 2026-12-14. Репозиторий `gxbriel-17/SounDo`; PR [#170](https://github.com/gxbriel-17/SounDo/pull/170), Issue [#42](https://github.com/gxbriel-17/SounDo/issues/42).

## Решение и статус

**Production не готов к переключению.** `PAYMENTS_ENABLED` остаётся `false`; Android `PRO_BACKEND_URL`, Cloudflare Worker, D1 и webhook не менялись. Cloudflare остаётся кандидатом для быстрого отката. Реальные платежи не выполнялись.

Реализация адаптера/упаковки и локальные проверки готовы. Развёртывание новой версии, применение миграции YDB, интеграционная проверка текущего кода с YDB и sandbox YooKassa здесь не подтверждены. Причина: заявленная цель (`cloud-drizzle-592/default`) не совпадает с ранее инвентаризированным стендом `soundo-cloud/default`; в `cloud-drizzle-592/default` были обнаружены только `soundo-deployer`, без YDB и Cloud Function, а связь биллинга с этим облаком не подтверждена. Не направлять автоматический deploy в другое облако.

## Код и упаковка

- `backend-pro-yc/` содержит HTTP API, YooKassa server-side payment/status/refund reconciliation, RS256 license, восстановление заказа и YDB store.
- Добавлен bundler `npm run build:function`: CJS bundle **2,824,009 байт**; проверенный ZIP — **556,665 байт**, ниже лимита прямой загрузки 3.5 MB. Object Storage не требуется, функции не удалялись.
- YDB rate-limit retention добавлена в базовую схему и отдельную миграцию `0002_rate_limit_retention.yql`; миграция нужна для существующей БД. В целевой `cloud-drizzle-592` её не применяли.
- Интеграционный скрипт `npm run test:integration` подготовлен, но требует staging DB и временный токен; в рамках этой проверки не запускался.
- `tools/yandex-cloud/deploy-pro-yc.ps1` теперь собирает single-file bundle и требует явно переданные cloud/folder/function/SA/YDB параметры; перед deploy он сверяет активные `yc cloud-id` и `folder-id` с целевыми.

## Фактические проверки

- `backend-pro-yc`: `npm ci --ignore-scripts`, `npm test` — **6/6 PASS**; `npm run build:function`, `node --check deploy/index.js`, локальный smoke bundle `/health` — **PASS**. Smoke не является проверкой развернутого endpoint.
- `backend-pro-worker`: `npm test` — **8/8 PASS**, `npm run typecheck` — **PASS**.
- Android: `:app:testDebugUnitTest` и `:app:assembleBenchmark` — **PASS**; Android source не менялся этим изменением.
- PR #170 GitHub Actions: последний run `49386840006`; `backend-tests` и `build-and-test` завершились за 2–3 секунды с `steps: []`; логов нет. Это не результат тестирования и не зелёный CI. Ранее в аккаунте GitHub отображалось ограничение платежей/spending limit; причина для этого run по логам недоступна. CI всё ещё требуется.
- Ранее владелец сообщил об успешном YDB integration и проверках с `OUKITELS11526013` на старой версии тестовой функции. Эти исторические результаты не подтверждают новую сборку/миграцию и здесь не повторялись.

## Развёрнутое окружение и ограничения доказательств

В PR/предыдущем отчёте описан стенд `soundo-cloud` (`b1g30o5bjql2fllmjpng`), DB `soundo-pro-test` (`etn348c95q1gqj2v3bak`), функция `soundo-pro-yc-test` (`d4ea86sr944i5465hkto`), публичный вызов `allUsers`, `PAYMENTS_ENABLED=false`. Ранее наблюдался `$latest` `d4etlldf9jvj6d4j1r06`; в другом историческом отчёте указана версия `d4e2rji8gqj268esqh7f`. Текущая версия после новых изменений не проверена; endpoint не объявляется обновлённым.

Запрошенный целевой `cloud-drizzle-592` (`b1gisrt39j0ml7jhopk7`), каталог `default` (`b1gm377q21i8m4ukebi0`) при последнем доступном read-only inventory содержал SA `soundo-deployer`, но не функцию/YDB/API Gateway. CLI в текущем checkout/сессии сейчас не доступен в PATH, поэтому подтвердить более свежие данные не удалось.

## Безопасность

- Публичный `allUsers` нужен для клиентского HTTPS API/webhook; это означает, что запуск функции доступен извне и сам по себе может создавать расход до применения внутрипроцессного rate limit.
- Клиентские order операции требуют случайный access token; recovery code — высокоэнтропийный. IP rate limit использует платформенный `sourceIp`, игнорируя caller `X-Forwarded-For`.
- Webhook рассматривается как сигнал: платёж и возвраты сверяются прямым запросом к YooKassa; подтверждённые сумма, валюта, SKU, статус и paid проверяются до выдачи лицензии. Идемпотентность повторной оплаты и webhook покрыта unit tests.
- В коде нет YooKassa production secrets; они не включались в APK. Но интеграционный auth/реальная YooKassa sandbox-конфигурация не проверены.
- CORS не разрешён, `OPTIONS` и неподдерживаемые методы получают `405`; это подходит native Android клиенту, но не browser web app.
- Нужен повторный security review окончательного deployed SHA и проверка логов без секретов перед production.

## Стоимость и ограничения квот

Последний прочитанный отчёт потребления `soundo-cloud` за 2026-12-14 показывал **0.000667784 ₽ начисления**, полностью покрытые грантом; фактический расход к оплате — 0 ₽ за этот период. По строкам: Functions — 0, YDB — 0, Monium — 0.000667784 ₽ (грант-offset). Это не доказывает постоянную бесплатность. В `cloud-drizzle-592` тестовая нагрузка не запускалась.

Cloud Functions и YDB имеют бесплатные месячные allowances; превышение тарифицируется. Notifications — не spend cap. Function invocation может быть оплачиваемым до rate-limit приложения. Поэтому постоянную стоимость 0 ₽ при публичном доступе гарантировать нельзя без механизма жёсткого лимита расходов. API Gateway, Object Storage и Lockbox не создавались для этой работы. Bundling позволил избежать Object Storage.

## Секреты и оставшиеся проверки

Для отдельной sandbox функции понадобятся `YOOKASSA_SHOP_ID`, sandbox `YOOKASSA_SECRET_KEY`, `PRO_LICENSE_PRIVATE_KEY_PKCS8`, `PRO_LICENSE_KEY_ID`, а также явные sandbox flags. Не передавать их в Android, Git, shell history, PR или логи. Выбрать и проверить разрешённый владельцем механизм хранения секретов; Lockbox пока не подключён. `PAYMENTS_ENABLED=true` не включать до sandbox acceptance.

1. Сверить целевое облако/каталог, billing association, YDB и функцию; подтвердить ID тестовых ресурсов. Не использовать `soundo-cloud` по умолчанию.
2. Запустить защищённый deployment script в подтверждённом контексте и создать только тестовую версию с платежами выключенными.
3. Проверить фактический `$latest`/версию, настройки доступа и HTTPS после deploy.
4. Применить `0002_rate_limit_retention.yql` к staging YDB; выполнить `npm run test:integration` на staging и проверить сохранение, транзакции, лимиты и очистку.
5. Настроить отдельные sandbox secrets безопасным способом; провести тестовую YooKassa оплату, webhook retry, restore, отмену и возврат без live credentials/real charge.
6. Убедиться в фактическом доступе из российской сети; проверить Android тестовый сценарий. Не менять production URL и webhook без отдельного подтверждения владельца.
7. Восстановить GitHub Actions billing; дождаться зелёного CI. После этого заново проверить ветку/PR и обновить Issue #42.

## План production и rollback

После отдельного разрешения владельца: сохранить Cloudflare Worker/D1 и его секреты; добавить проверенные production secrets только в утверждённое хранилище; убедиться, что YDB содержит нужные заказы/лицензии или согласован безопасный cutover; прогнать финальные backend/Android/network checks; включить webhook и backend URL в согласованном порядке; проверить PRO на реальном устройстве. При сбое вернуть Android backend URL и YooKassa webhook на Cloudflare. Ни один из этих production шагов сейчас не выполнен.

## Итог

Код готов к следующему staging циклу, но **не готов к production**: целевое облако пока не содержит нужных ресурсов, новый deploy и интеграционные проверки отсутствуют, sandbox credentials/test payment не проверены, расходы могут выйти за бесплатные allowances, а CI заблокирован на аккаунте. Issue #42 остаётся открытым.
