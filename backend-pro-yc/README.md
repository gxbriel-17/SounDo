# SounDo PRO Backend — Yandex Cloud Functions + YDB Serverless

Node.js 20+ serverless implementation of the SounDo PRO payment backend (`backend-pro-worker` parity) targeting Yandex Cloud Functions (`handler` in `src/handler.mjs`) and YDB Serverless (`src/ydb-store.mjs`).

## Schema (`schema/0001_initial.yql`)
- `pro_orders` (`id`, `access_token_sha256`, `recovery_code_sha256` unique index, `status`, timestamps)
- `pro_payment_attempts` (`id`, `order_id`, `idempotence_key` unique index, `payment_token_sha256`, `payment_id` unique index, `status`, `is_test`, timestamps)
- `pro_active_attempts` (`order_id` PK -> `attempt_id`) — transactional replacement for SQLite partial unique index `pro_one_active_attempt_per_order`
- `pro_request_limits` (`bucket_key` PK, `request_count`, `window_ends_at`, `expire_at` with 15-minute TTL and expiry index)

## Local Verification and Deployment Bundle
```bash
npm ci
npm test
npm run build:function
```

`build:function` creates `deploy/` with a single minified CommonJS bundle and a minimal package manifest. The generated ZIP was measured at about 0.56 MB, below the direct Cloud Functions upload limit; it does not need `node_modules` or an Object Storage bucket. Upload the `deploy/` directory with entrypoint `index.handler`. Do not deploy the source folder with `node_modules`.

The bundle uses the Cloud Function invocation context IAM token for YDB. It fails closed if the token is absent; the function must have its runtime service account assigned. No service-account key is embedded in the bundle or environment. Serializable writes retry a bounded number of times when YDB invalidates conflicting transaction locks.

## YDB Schema Changes

For new databases, apply `schema/0001_initial.yql`. For a database that already has the initial schema, apply `schema/0002_rate_limit_retention.yql` once before deploying the matching application code. It adds a 15-minute TTL after rate-limit-window expiry and an expiry index; YDB may physically remove rows later than the TTL time.

## YDB Integration Test

Run only against a disposable/staging database after its schema migrations are applied. Set `YDB_TEST_ENDPOINT`, `YDB_TEST_DATABASE`, and `YDB_ACCESS_TOKEN_CREDENTIALS` in the current process environment, then run:

```bash
npm run test:integration
```

The test inserts a random order and request-limit bucket, verifies committed order/status changes through a separate SDK driver, checks concurrent active-attempt idempotency, rate-limit rollover and terminal release, and removes its own rows in a `finally` block. It never calls YooKassa.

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
