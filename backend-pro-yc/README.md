# SounDo PRO Backend — Yandex Cloud Functions + YDB Serverless

Node.js 20+ serverless implementation of the SounDo PRO payment backend (`backend-pro-worker` parity) targeting Yandex Cloud Functions (`handler` in `src/handler.mjs`) and YDB Serverless (`src/ydb-store.mjs`).

## Schema (`schema/0001_initial.yql`)
- `pro_orders` (`id`, `access_token_sha256`, `recovery_code_sha256` unique index, `status`, timestamps)
- `pro_payment_attempts` (`id`, `order_id`, `idempotence_key` unique index, `payment_token_sha256`, `payment_id` unique index, `status`, `is_test`, timestamps)
- `pro_active_attempts` (`order_id` PK -> `attempt_id`) — transactional replacement for SQLite partial unique index `pro_one_active_attempt_per_order`
- `pro_request_limits` (`bucket_key` PK, `request_count`, `window_ends_at`)

## Local Verification
```bash
npm install
npm test
```

## Required Runtime Environment Variables
- `YDB_ENDPOINT`
- `YDB_DATABASE`
- `YOOKASSA_SHOP_ID`
- `YOOKASSA_SECRET_KEY`
- `PRO_LICENSE_PRIVATE_KEY_PKCS8`
- `PRO_LICENSE_KEY_ID`
- `PAYMENTS_ENABLED` (`"true"` to enable `/v1/orders/:id/payment`)
- `YOOKASSA_EXPECT_TEST` (`"true"` for YooKassa test shop) or `MANUAL_RECEIPTS_CONFIRMED` (`"true"` for production)
- `YK_MOBILE_TOKEN_PAYMENTS_CONFIRMED` (`"true"`)
