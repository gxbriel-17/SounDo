import assert from "node:assert/strict";
import crypto from "node:crypto";
import ydbSdk from "ydb-sdk";
const { TypedValues } = ydbSdk;
import { YdbProStore } from "../src/ydb-store.mjs";

const endpoint = process.env.YDB_TEST_ENDPOINT || process.env.YDB_ENDPOINT;
const database = process.env.YDB_TEST_DATABASE || process.env.YDB_DATABASE;
if (!endpoint || !database || !process.env.YDB_ACCESS_TOKEN_CREDENTIALS) {
  throw new Error("Set YDB_TEST_ENDPOINT, YDB_TEST_DATABASE, and YDB_ACCESS_TOKEN_CREDENTIALS for an isolated test database.");
}

const store = new YdbProStore({ endpoint, database });
const persistenceVerifier = new YdbProStore({ endpoint, database });
const now = Date.now();
const orderId = crypto.randomUUID();
const recoveryHash = crypto.randomBytes(32).toString("base64url");
const accessHash = crypto.randomBytes(32).toString("base64url");
const bucketKey = `integration:${crypto.randomUUID()}`;

try {
  await store.createOrder({ id: orderId, accessTokenSha256: accessHash, recoveryCodeSha256: recoveryHash, now });
  const byId = await store.getOrderById(orderId);
  const byRecovery = await store.getOrderByRecoveryHash(recoveryHash);
  assert.equal(byId?.id, orderId);
  assert.equal(byRecovery?.id, orderId);
  assert.equal((await persistenceVerifier.getOrderById(orderId))?.status, "ready", "a fresh driver must read the committed order");

  const attempts = await Promise.all(Array.from({ length: 8 }, () => store.createOrReuseActiveAttempt(orderId, now + 1)));
  assert.equal(new Set(attempts.map((attempt) => attempt.id)).size, 1, "concurrent calls must share one active attempt");

  const attempt = attempts[0];
  const paymentTokenHash = crypto.randomBytes(32).toString("base64url");
  const bound = await store.bindAttemptToken(attempt.id, paymentTokenHash, now + 2);
  assert.equal(bound?.payment_token_sha256, paymentTokenHash);
  assert.equal(await store.rejectAttempt(attempt.id, orderId, now + 3), true);
  assert.equal((await persistenceVerifier.getLatestAttempt(orderId))?.status, "rejected", "a definitive provider rejection must persist");
  assert.equal((await persistenceVerifier.getOrderById(orderId))?.status, "ready", "a rejected token must release the pending order");
  const retryAttempt = await store.createOrReuseActiveAttempt(orderId, now + 4);
  assert.notEqual(retryAttempt.id, attempt.id, "a fresh token must get a new idempotency attempt after definitive rejection");

  assert.equal(await store.allowRequest(bucketKey, 2, 1_000, now), true);
  assert.equal(await store.allowRequest(bucketKey, 2, 1_000, now + 1), true);
  assert.equal(await store.allowRequest(bucketKey, 2, 1_000, now + 2), false);
  assert.equal(await store.allowRequest(bucketKey, 2, 1_000, now + 1_000), true);

  await store.markOrderAndAttemptStatus({
    attemptId: retryAttempt.id,
    orderId,
    attemptStatus: "canceled",
    orderStatus: "canceled",
    now: now + 1_001,
  });
  assert.equal((await persistenceVerifier.getOrderById(orderId))?.status, "canceled", "a fresh driver must read the committed status update");
  const nextAttempt = await store.createOrReuseActiveAttempt(orderId, now + 1_002);
  assert.notEqual(nextAttempt.id, retryAttempt.id, "terminal attempts must release the active-order slot");

  process.stdout.write("YDB integration: persistence, concurrent active-attempt idempotency, rejected-token release, rate-limit rollover, and terminal release PASS\n");
} finally {
  await store.withSession(async (session) => {
    await session.executeQuery(
      `
        DECLARE $id AS Utf8;
        DECLARE $bucket AS Utf8;
        DELETE FROM pro_active_attempts WHERE order_id = $id;
        DELETE FROM pro_payment_attempts WHERE order_id = $id;
        DELETE FROM pro_orders WHERE id = $id;
        DELETE FROM pro_request_limits WHERE bucket_key = $bucket;
      `,
      { $id: TypedValues.utf8(orderId), $bucket: TypedValues.utf8(bucketKey) },
    );
  }).finally(async () => {
    await Promise.all([store.driver?.destroy(), persistenceVerifier.driver?.destroy()]);
  });
}
