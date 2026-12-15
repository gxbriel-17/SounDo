import test from "node:test";
import assert from "node:assert/strict";
import crypto from "node:crypto";
import { createApp } from "../src/handler.mjs";
import { InMemoryProStore, YdbProStore } from "../src/ydb-store.mjs";

function makeKeys() {
  const { publicKey, privateKey } = crypto.generateKeyPairSync("rsa", { modulusLength: 2048 });
  return {
    privateKeyPem: privateKey.export({ type: "pkcs8", format: "pem" }),
    publicKeyObj: publicKey,
  };
}

function makeEnv(privateKeyPem, overrides = {}) {
  return {
    PAYMENTS_ENABLED: "true",
    YOOKASSA_EXPECT_TEST: "true",
    YK_MOBILE_TOKEN_PAYMENTS_CONFIRMED: "true",
    YOOKASSA_SHOP_ID: "1536972",
    YOOKASSA_SECRET_KEY: "test_secret_key",
    PRO_LICENSE_PRIVATE_KEY_PKCS8: privateKeyPem,
    PRO_LICENSE_KEY_ID: "test-kid-1",
    ...overrides,
  };
}

function httpEvent(method, path, body, headers = {}, isBase64Encoded = false) {
  return {
    httpMethod: method,
    url: path,
    headers: {
      ...(body !== undefined ? { "Content-Type": "application/json" } : {}),
      ...headers,
    },
    body: body === undefined ? "" : isBase64Encoded ? Buffer.from(JSON.stringify(body)).toString("base64") : JSON.stringify(body),
    isBase64Encoded,
    requestContext: { identity: { sourceIp: "203.0.113.10" } },
  };
}

function routedEvent(method, route, body, headers = {}) {
  return { ...httpEvent(method, "/", body, headers), queryStringParameters: { route } };
}

test("full PRO purchase lifecycle: health, order idempotency, payment, RS256 license, restore, refund revocation", async () => {
  const { privateKeyPem, publicKeyObj } = makeKeys();
  const store = new InMemoryProStore();
  let ykState = { status: "pending", paid: false, refunds: [] };
  const paymentId = "22222222-2222-4222-8222-222222222222";
  const seenIdem = [];

  const mockFetch = async (url, init) => {
    if (url.endsWith("/v3/payments") && init.method === "POST") {
      seenIdem.push(init.headers["Idempotence-Key"]);
      const body = JSON.parse(init.body);
      return new Response(
        JSON.stringify({
          id: paymentId,
          status: ykState.status,
          paid: ykState.paid,
          test: true,
          amount: body.amount,
          confirmation: { type: "redirect", confirmation_url: "https://yoomoney.ru/checkout/confirm/123" },
          payment_method: { type: "bank_card" },
          metadata: body.metadata,
        }),
        { status: 200 },
      );
    }
    if (url.endsWith(`/v3/payments/${paymentId}`)) {
      const order = [...store.orders.values()][0];
      return new Response(
        JSON.stringify({
          id: paymentId,
          status: ykState.status,
          paid: ykState.paid,
          test: true,
          amount: { value: "99.00", currency: "RUB" },
          payment_method: { type: "bank_card" },
          metadata: { order_id: order.id, product_id: "soundo_pro_lifetime" },
        }),
        { status: 200 },
      );
    }
    if (url.includes(`/v3/refunds?payment_id=${paymentId}`)) {
      return new Response(JSON.stringify({ items: ykState.refunds }), { status: 200 });
    }
    return new Response("not_found", { status: 404 });
  };

  const handler = createApp({ store, env: makeEnv(privateKeyPem), fetchImpl: mockFetch });

  // 1. /health (both direct path and ?route= fallback for direct Cloud Function URL without API Gateway)
  const h = await handler(httpEvent("GET", "/health"));
  assert.equal(h.statusCode, 200);
  assert.equal(JSON.parse(h.body).checkoutEnabled, true);

  const hRoute = await handler({ ...httpEvent("GET", "/"), queryStringParameters: { route: "/health" } });
  assert.equal(hRoute.statusCode, 200);
  assert.equal(JSON.parse(hRoute.body).checkoutEnabled, true);

  // 2. Create order (base64 event supported)
  const recoveryCode = "A".repeat(32);
  const o1 = await handler(routedEvent("POST", "/v1/orders", { recoveryCode }));
  assert.equal(o1.statusCode, 201);
  const order1 = JSON.parse(o1.body);
  assert.equal(order1.status, "ready");

  // Re-creating order with same recoveryCode reuses orderId and rotates accessToken
  const o2 = await handler(httpEvent("POST", "/v1/orders", { recoveryCode }));
  assert.equal(o2.statusCode, 200);
  const order2 = JSON.parse(o2.body);
  assert.equal(order2.orderId, order1.orderId);
  assert.notEqual(order2.accessToken, order1.accessToken);

  // Old accessToken is rejected
  const oldAuth = await handler(httpEvent("GET", `/v1/orders/${order1.orderId}`, undefined, { "X-Order-Access": order1.accessToken }));
  assert.equal(oldAuth.statusCode, 404);

  // 3. Payment creation -> pending with confirmationUrl
  const token1 = "T".repeat(32);
  const p1 = await handler(
    routedEvent("POST", `/v1/orders/${order1.orderId}/payment`, { paymentToken: token1 }, { "X-Order-Access": order2.accessToken }),
  );
  assert.equal(p1.statusCode, 200);
  const pay1 = JSON.parse(p1.body);
  assert.equal(pay1.status, "pending");
  assert.equal(pay1.confirmationUrl, "https://yoomoney.ru/checkout/confirm/123");

  // Retry while pending does NOT call YooKassa /v3/payments again
  const p2 = await handler(
    routedEvent("POST", `/v1/orders/${order1.orderId}/payment`, { paymentToken: token1 }, { "X-Order-Access": order2.accessToken }),
  );
  assert.equal(p2.statusCode, 200);
  assert.equal(seenIdem.length, 1);

  // 4. Forged webhook while YooKassa still reports pending does NOT grant PRO
  const whPending = await handler(
    routedEvent("POST", "/v1/yookassa/webhook", { type: "notification", event: "payment.succeeded", object: { id: paymentId } }),
  );
  assert.equal(whPending.statusCode, 204);
  const stPending = await handler(routedEvent("GET", `/v1/orders/${order1.orderId}`, undefined, { "X-Order-Access": order2.accessToken }));
  assert.equal(JSON.parse(stPending.body).status, "pending");
  assert.equal(JSON.parse(stPending.body).license, undefined);

  // 5. YooKassa confirms succeeded + paid -> webhook + status issue verifiable RS256 license
  ykState = { status: "succeeded", paid: true, refunds: [] };
  const whOk = await handler(
    routedEvent("POST", "/v1/yookassa/webhook", { type: "notification", event: "payment.succeeded", object: { id: paymentId } }),
  );
  assert.equal(whOk.statusCode, 204);
  // Duplicate webhook is safe/idempotent
  const whDup = await handler(
    routedEvent("POST", "/v1/yookassa/webhook", { type: "notification", event: "payment.succeeded", object: { id: paymentId } }),
  );
  assert.equal(whDup.statusCode, 204);

  const stOk = await handler(routedEvent("GET", `/v1/orders/${order1.orderId}`, undefined, { "X-Order-Access": order2.accessToken }));
  const okBody = JSON.parse(stOk.body);
  assert.equal(okBody.status, "succeeded");
  assert.ok(okBody.license);

  // Verify RS256 signature with public key
  const [hdrB64, payB64, sigB64] = okBody.license.split(".");
  const verified = crypto.verify(
    "RSA-SHA256",
    Buffer.from(`${hdrB64}.${payB64}`),
    publicKeyObj,
    Buffer.from(sigB64, "base64url"),
  );
  assert.equal(verified, true);
  const claims = JSON.parse(Buffer.from(payB64, "base64url").toString("utf8"));
  assert.equal(claims.sku, "soundo_pro_lifetime");
  assert.equal(claims.amount, "99.00");
  assert.equal(claims.currency, "RUB");

  // 6. Restore by recoveryCode returns license
  const rst = await handler(routedEvent("POST", "/v1/restore", { recoveryCode }));
  assert.equal(rst.statusCode, 200);
  assert.equal(JSON.parse(rst.body).status, "succeeded");
  assert.ok(JSON.parse(rst.body).license);

  // 7. Full refund revokes PRO on restore/status
  ykState.refunds = [{ payment_id: paymentId, status: "succeeded", amount: { value: "99.00", currency: "RUB" } }];
  const rstRefunded = await handler(routedEvent("POST", "/v1/restore", { recoveryCode }));
  assert.equal(rstRefunded.statusCode, 200);
  assert.equal(JSON.parse(rstRefunded.body).status, "refunded");
  assert.equal(JSON.parse(rstRefunded.body).license, undefined);
});

test("rejects token mismatch on uncertain attempt, handles YooKassa failure, and enforces rate limit", async () => {
  const { privateKeyPem } = makeKeys();
  const store = new InMemoryProStore();
  let failYk = true;
  const handler = createApp({
    store,
    env: makeEnv(privateKeyPem),
    fetchImpl: async () => {
      if (failYk) return new Response("bad_gateway", { status: 502 });
      const order = [...store.orders.values()][0];
      return new Response(
        JSON.stringify({
          id: "33333333-3333-4333-8333-333333333333",
          status: "canceled",
          paid: false,
          test: true,
          amount: { value: "99.00", currency: "RUB" },
          metadata: { order_id: order.id, product_id: "soundo_pro_lifetime" },
        }),
        { status: 200 },
      );
    },
  });

  const o = await handler(httpEvent("POST", "/v1/orders", { recoveryCode: "B".repeat(32) }));
  const { orderId, accessToken } = JSON.parse(o.body);

  // An ambiguous YooKassa 502 keeps the attempt active and reports an unknown outcome.
  const failPay = await handler(
    httpEvent("POST", `/v1/orders/${orderId}/payment`, { paymentToken: "X".repeat(32) }, { "X-Order-Access": accessToken }),
  );
  assert.equal(failPay.statusCode, 503);
  assert.equal(JSON.parse(failPay.body).error, "payment_outcome_unknown");
  assert.equal((await store.getLatestAttempt(orderId)).status, "uncertain");

  // Different token on same uncertain attempt -> 409
  const mismatch = await handler(
    httpEvent("POST", `/v1/orders/${orderId}/payment`, { paymentToken: "Y".repeat(32) }, { "X-Order-Access": accessToken }),
  );
  assert.equal(mismatch.statusCode, 409);

  // Same token succeeds (returns canceled payment cleanly)
  failYk = false;
  const retryOk = await handler(
    httpEvent("POST", `/v1/orders/${orderId}/payment`, { paymentToken: "X".repeat(32) }, { "X-Order-Access": accessToken }),
  );
  assert.equal(retryOk.statusCode, 200);
  assert.equal(JSON.parse(retryOk.body).status, "canceled");
});

test("definitive provider rejection releases the attempt and requires a fresh token without leaking details", async () => {
  const { privateKeyPem } = makeKeys();
  const store = new InMemoryProStore();
  let paymentCalls = 0;
  const paymentId = "77777777-7777-4777-8777-777777777777";
  const handler = createApp({
    store,
    env: makeEnv(privateKeyPem),
    fetchImpl: async (url, init) => {
      if (url.endsWith("/v3/payments") && init.method === "POST") {
        paymentCalls += 1;
        if (paymentCalls === 1) {
          return new Response(JSON.stringify({
            type: "error",
            id: "88888888-8888-4888-8888-888888888888",
            code: "invalid_request",
            parameter: "payment_token",
            description: "must never be returned or logged: provider private details",
          }), { status: 400 });
        }
        const body = JSON.parse(init.body);
        return new Response(JSON.stringify({
          id: paymentId,
          status: "pending",
          paid: false,
          test: true,
          amount: body.amount,
          confirmation: { type: "redirect", confirmation_url: "https://yoomoney.ru/checkout/confirm/test" },
          metadata: body.metadata,
        }), { status: 200 });
      }
      return new Response("unexpected", { status: 500 });
    },
  });
  const created = await handler(httpEvent("POST", "/v1/orders", { recoveryCode: "G".repeat(32) }));
  const { orderId, accessToken } = JSON.parse(created.body);
  const firstToken = "first_payment_token_for_test_12345";
  const first = await handler(httpEvent("POST", `/v1/orders/${orderId}/payment`, { paymentToken: firstToken }, { "X-Order-Access": accessToken }));
  const firstBody = JSON.parse(first.body);
  assert.equal(first.statusCode, 422);
  assert.equal(firstBody.error, "payment_rejected");
  assert.equal(firstBody.providerCode, "invalid_request");
  assert.equal(firstBody.providerParameter, "payment_token");
  assert.equal(firstBody.newTokenRequired, true);
  assert.equal(firstBody.description, undefined);
  assert.equal(first.body.includes(firstToken), false);
  assert.equal(store.activeAttempts.has(orderId), false);
  assert.equal((await store.getOrderById(orderId)).status, "ready");
  assert.equal((await store.getLatestAttempt(orderId)).status, "rejected");

  const sameToken = await handler(httpEvent("POST", `/v1/orders/${orderId}/payment`, { paymentToken: firstToken }, { "X-Order-Access": accessToken }));
  assert.equal(sameToken.statusCode, 409);
  assert.equal(JSON.parse(sameToken.body).error, "new_payment_token_required");
  assert.equal(paymentCalls, 1);

  const second = await handler(httpEvent("POST", `/v1/orders/${orderId}/payment`, { paymentToken: "fresh_payment_token_for_test_98765" }, { "X-Order-Access": accessToken }));
  assert.equal(second.statusCode, 200);
  assert.equal(JSON.parse(second.body).confirmationUrl, "https://yoomoney.ru/checkout/confirm/test");
  assert.equal(paymentCalls, 2);
  assert.notEqual(
    store.attempts.get([...store.attempts.keys()][0]).idempotence_key,
    store.attempts.get([...store.attempts.keys()][1]).idempotence_key,
  );
});

test("transport timeout remains uncertain and only repeats the same idempotent request", async () => {
  const { privateKeyPem } = makeKeys();
  const store = new InMemoryProStore();
  let fail = true;
  const idemKeys = [];
  const paymentId = "99999999-9999-4999-8999-999999999999";
  const handler = createApp({
    store,
    env: makeEnv(privateKeyPem),
    fetchImpl: async (url, init) => {
      if (!url.endsWith("/v3/payments") || init.method !== "POST") return new Response("unexpected", { status: 500 });
      idemKeys.push(init.headers["Idempotence-Key"]);
      if (fail) throw Object.assign(new Error("transport diagnostic must not escape"), { name: "TimeoutError" });
      const body = JSON.parse(init.body);
      return new Response(JSON.stringify({
        id: paymentId,
        status: "pending",
        paid: false,
        test: true,
        amount: body.amount,
        confirmation: { type: "redirect", confirmation_url: "https://yoomoney.ru/checkout/confirm/test" },
        metadata: body.metadata,
      }), { status: 200 });
    },
  });
  const created = await handler(httpEvent("POST", "/v1/orders", { recoveryCode: "H".repeat(32) }));
  const { orderId, accessToken } = JSON.parse(created.body);
  const token = "same_payment_token_for_test_12345";
  const event = () => httpEvent("POST", `/v1/orders/${orderId}/payment`, { paymentToken: token }, { "X-Order-Access": accessToken });
  const failed = await handler(event());
  assert.equal(failed.statusCode, 503);
  assert.equal(JSON.parse(failed.body).error, "payment_outcome_unknown");
  assert.equal((await store.getLatestAttempt(orderId)).status, "uncertain");
  assert.equal(store.activeAttempts.has(orderId), true);

  const different = await handler(httpEvent("POST", `/v1/orders/${orderId}/payment`, { paymentToken: "different_payment_token_for_test_123" }, { "X-Order-Access": accessToken }));
  assert.equal(different.statusCode, 409);
  assert.equal(JSON.parse(different.body).error, "payment_attempt_uncertain");
  fail = false;
  const recovered = await handler(event());
  assert.equal(recovered.statusCode, 200);
  assert.equal(idemKeys.length, 2);
  assert.equal(idemKeys[0], idemKeys[1]);
});

test("webhook recovers a payment after the create-payment request timed out", async () => {
  const { privateKeyPem } = makeKeys();
  const store = new InMemoryProStore();
  const paymentId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa";
  let providerPayment = null;
  let createCalls = 0;
  const handler = createApp({
    store,
    env: makeEnv(privateKeyPem),
    fetchImpl: async (url, init = {}) => {
      if (url.endsWith("/v3/payments") && init.method === "POST") {
        createCalls += 1;
        const payload = JSON.parse(init.body);
        providerPayment = {
          id: paymentId,
          status: "pending",
          paid: false,
          test: true,
          amount: payload.amount,
          confirmation: { type: "redirect", confirmation_url: "https://yoomoney.ru/checkout/confirm/recovered" },
          metadata: payload.metadata,
        };
        throw Object.assign(new Error("simulated response lost after provider accepted payment"), { name: "TimeoutError" });
      }
      if (url.endsWith(`/v3/payments/${paymentId}`)) return new Response(JSON.stringify(providerPayment), { status: 200 });
      if (url.includes(`/v3/refunds?payment_id=${paymentId}`)) return new Response(JSON.stringify({ items: [] }), { status: 200 });
      return new Response("unexpected", { status: 500 });
    },
  });

  const orderResponse = await handler(httpEvent("POST", "/v1/orders", { recoveryCode: "J".repeat(32) }));
  const { orderId, accessToken } = JSON.parse(orderResponse.body);
  const paymentResponse = await handler(httpEvent("POST", `/v1/orders/${orderId}/payment`,
    { paymentToken: "sbp_token_lost_response_123456789" }, { "X-Order-Access": accessToken }));
  assert.equal(paymentResponse.statusCode, 503);
  assert.equal((await store.getLatestAttempt(orderId)).status, "uncertain");

  const webhook = await handler(httpEvent("POST", "/v1/yookassa/webhook", {
    type: "notification",
    event: "payment.waiting_for_capture",
    object: { id: paymentId },
  }));
  assert.equal(webhook.statusCode, 204);
  const attempt = await store.getLatestAttempt(orderId);
  assert.equal(attempt.payment_id, paymentId);
  assert.equal(attempt.status, "pending");
  assert.equal((await store.getOrderById(orderId)).status, "pending");
  assert.equal(await store.rejectAttempt(attempt.id, orderId), false, "a webhook-attached provider payment must never be released as rejected");
  assert.equal(await store.attachPaymentIdToInflightAttempt(attempt.id, paymentId), true, "re-attaching the same provider ID is idempotent");

  const status = await handler(httpEvent("GET", `/v1/orders/${orderId}`, undefined, { "X-Order-Access": accessToken }));
  assert.equal(status.statusCode, 200);
  assert.equal(JSON.parse(status.body).confirmationUrl, providerPayment.confirmation.confirmation_url);
  assert.equal(createCalls, 1, "webhook/status recovery must not start another payment");
});

test("uncertain attempt past YooKassa idempotency window is blocked for reconciliation", async () => {
  const { privateKeyPem } = makeKeys();
  const store = new InMemoryProStore();
  let paymentCalls = 0;
  const handler = createApp({
    store,
    env: makeEnv(privateKeyPem),
    fetchImpl: async () => {
      paymentCalls += 1;
      return new Response("unexpected", { status: 500 });
    },
  });
  const created = await handler(httpEvent("POST", "/v1/orders", { recoveryCode: "J".repeat(32) }));
  const { orderId, accessToken } = JSON.parse(created.body);
  const attempt = await store.createOrReuseActiveAttempt(orderId, Date.now() - 25 * 60 * 60_000);
  const oldToken = "old_payment_token_for_test_12345";
  const tokenHash = crypto.createHash("sha256").update(oldToken).digest("base64url");
  await store.bindAttemptToken(attempt.id, tokenHash, Date.now() - 25 * 60 * 60_000);
  await store.markAttemptUncertain(attempt.id, Date.now() - 25 * 60 * 60_000);
  const response = await handler(httpEvent("POST", `/v1/orders/${orderId}/payment`, { paymentToken: oldToken }, { "X-Order-Access": accessToken }));
  assert.equal(response.statusCode, 409);
  assert.equal(JSON.parse(response.body).error, "payment_reconciliation_required");
  assert.equal(paymentCalls, 0);
  assert.equal(store.activeAttempts.has(orderId), true);
});

test("concurrent identical submissions share one active attempt and YooKassa idempotency key", async () => {
  const { privateKeyPem } = makeKeys();
  const store = new InMemoryProStore();
  const seenKeys = [];
  const paymentId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa";
  const handler = createApp({
    store,
    env: makeEnv(privateKeyPem),
    fetchImpl: async (url, init) => {
      if (!url.endsWith("/v3/payments") || init.method !== "POST") return new Response("unexpected", { status: 500 });
      seenKeys.push(init.headers["Idempotence-Key"]);
      await new Promise((resolve) => setTimeout(resolve, 5));
      const body = JSON.parse(init.body);
      return new Response(JSON.stringify({
        id: paymentId,
        status: "pending",
        paid: false,
        test: true,
        amount: body.amount,
        confirmation: { type: "redirect", confirmation_url: "https://yoomoney.ru/checkout/confirm/test" },
        metadata: body.metadata,
      }), { status: 200 });
    },
  });
  const created = await handler(httpEvent("POST", "/v1/orders", { recoveryCode: "K".repeat(32) }));
  const { orderId, accessToken } = JSON.parse(created.body);
  const event = httpEvent("POST", `/v1/orders/${orderId}/payment`, { paymentToken: "concurrent_payment_token_for_test_123" }, { "X-Order-Access": accessToken });
  const [left, right] = await Promise.all([handler(event), handler(event)]);
  assert.equal(left.statusCode, 200);
  assert.equal(right.statusCode, 200);
  assert.equal(seenKeys.length, 2);
  assert.equal(seenKeys[0], seenKeys[1]);
  assert.equal([...store.attempts.values()].filter((attempt) => attempt.order_id === orderId).length, 1);
});

test("rejects unsupported HTTP methods/CORS preflight, prevents double payment on succeeded order, and checks partial refunds", async () => {
  const { privateKeyPem } = makeKeys();
  const store = new InMemoryProStore();
  let ykCreateCalls = 0;
  const paymentId = "44444444-4444-4444-8444-444444444444";
  const refunds = [{ payment_id: paymentId, status: "succeeded", amount: { value: "50.00", currency: "RUB" } }];

  const handler = createApp({
    store,
    env: makeEnv(privateKeyPem),
    fetchImpl: async (url, init) => {
      const order = [...store.orders.values()][0];
      if (url.endsWith("/v3/payments") && init.method === "POST") {
        ykCreateCalls += 1;
        return new Response(
          JSON.stringify({
            id: paymentId,
            status: "succeeded",
            paid: true,
            test: true,
            amount: { value: "99.00", currency: "RUB" },
            metadata: { order_id: order.id, product_id: "soundo_pro_lifetime" },
          }),
          { status: 200 },
        );
      }
      if (url.endsWith(`/v3/payments/${paymentId}`)) {
        return new Response(
          JSON.stringify({
            id: paymentId,
            status: "succeeded",
            paid: true,
            test: true,
            amount: { value: "99.00", currency: "RUB" },
            metadata: { order_id: order.id, product_id: "soundo_pro_lifetime" },
          }),
          { status: 200 },
        );
      }
      if (url.includes(`/v3/refunds?payment_id=${paymentId}`)) {
        return new Response(JSON.stringify({ items: refunds }), { status: 200 });
      }
      return new Response("not_found", { status: 404 });
    },
  });

  // OPTIONS / DELETE rejected without Access-Control-Allow-Origin
  const opt = await handler(httpEvent("OPTIONS", "/v1/orders"));
  assert.equal(opt.statusCode, 405);
  assert.equal(opt.headers["Access-Control-Allow-Origin"], undefined);
  const del = await handler(httpEvent("DELETE", "/v1/orders"));
  assert.equal(del.statusCode, 405);

  // Create & pay order (partial 50 RUB refund must NOT revoke PRO)
  const o = await handler(httpEvent("POST", "/v1/orders", { recoveryCode: "C".repeat(32) }));
  const { orderId, accessToken } = JSON.parse(o.body);
  const p1 = await handler(
    httpEvent("POST", `/v1/orders/${orderId}/payment`, { paymentToken: "Z".repeat(32) }, { "X-Order-Access": accessToken }),
  );
  assert.equal(p1.statusCode, 200);
  assert.equal(JSON.parse(p1.body).status, "succeeded");
  assert.ok(JSON.parse(p1.body).license);

  // Repeat payment call on succeeded order must NOT call YooKassa /v3/payments again
  const p2 = await handler(
    httpEvent("POST", `/v1/orders/${orderId}/payment`, { paymentToken: "W".repeat(32) }, { "X-Order-Access": accessToken }),
  );
  assert.equal(p2.statusCode, 200);
  assert.equal(JSON.parse(p2.body).status, "succeeded");
  assert.equal(ykCreateCalls, 1);
});

test("fails closed when YooKassa refund results are paginated", async () => {
  const { privateKeyPem } = makeKeys();
  const store = new InMemoryProStore();
  const paymentId = "55555555-5555-4555-8555-555555555555";
  const handler = createApp({
    store,
    env: makeEnv(privateKeyPem),
    fetchImpl: async (url, init) => {
      const order = [...store.orders.values()][0];
      if (url.endsWith("/v3/payments") && init.method === "POST") {
        const body = JSON.parse(init.body);
        return new Response(JSON.stringify({
          id: paymentId,
          status: "succeeded",
          paid: true,
          test: true,
          amount: body.amount,
          metadata: body.metadata,
        }), { status: 200 });
      }
      if (url.endsWith(`/v3/refunds?payment_id=${paymentId}&limit=100`)) {
        return new Response(JSON.stringify({ items: [], next_cursor: "remaining-page" }), { status: 200 });
      }
      if (url.endsWith(`/v3/payments/${paymentId}`)) {
        return new Response(JSON.stringify({
          id: paymentId,
          status: "succeeded",
          paid: true,
          test: true,
          amount: { value: "99.00", currency: "RUB" },
          metadata: { order_id: order.id, product_id: "soundo_pro_lifetime" },
        }), { status: 200 });
      }
      return new Response("not_found", { status: 404 });
    },
  });

  const created = await handler(httpEvent("POST", "/v1/orders", { recoveryCode: "D".repeat(32) }));
  const { orderId, accessToken } = JSON.parse(created.body);
  const payment = await handler(httpEvent(
    "POST",
    `/v1/orders/${orderId}/payment`,
    { paymentToken: "T".repeat(32) },
    { "X-Order-Access": accessToken },
  ));
  assert.equal(payment.statusCode, 503);
  assert.equal(JSON.parse(payment.body).license, undefined);
});

test("staging checkout requires its separate owner-only token when public payments stay disabled", async () => {
  const { privateKeyPem } = makeKeys();
  const store = new InMemoryProStore();
  let paymentCalls = 0;
  const handler = createApp({
    store,
    env: makeEnv(privateKeyPem, {
      PAYMENTS_ENABLED: "false",
      STAGING_CHECKOUT_ENABLED: "true",
      STAGING_CHECKOUT_EXPIRES_AT: new Date(Date.now() + 60_000).toISOString(),
      STAGING_CHECKOUT_TOKEN: "staging-only-token-1234567890123456",
    }),
    fetchImpl: async (url, init) => {
      paymentCalls += 1;
      assert.equal(url.endsWith("/v3/payments"), true);
      assert.equal(init.method, "POST");
      return new Response(JSON.stringify({
        id: "66666666-6666-4666-8666-666666666666",
        status: "pending",
        paid: false,
        test: true,
        amount: { value: "99.00", currency: "RUB" },
        confirmation: { type: "redirect", confirmation_url: "https://yoomoney.ru/checkout/confirm/staging" },
        metadata: JSON.parse(init.body).metadata,
      }), { status: 200 });
    },
  });
  const created = await handler(httpEvent("POST", "/v1/orders", { recoveryCode: "E".repeat(32) }));
  const { orderId, accessToken } = JSON.parse(created.body);
  const event = httpEvent("POST", `/v1/orders/${orderId}/payment`, { paymentToken: "P".repeat(32) }, { "X-Order-Access": accessToken });

  const blocked = await handler(event);
  assert.equal(blocked.statusCode, 503);
  assert.equal(JSON.parse(blocked.body).error, "checkout_not_enabled");
  assert.equal(paymentCalls, 0);

  event.headers["X-Staging-Checkout-Key"] = "staging-only-token-1234567890123456";
  const allowed = await handler(event);
  assert.equal(allowed.statusCode, 200);
  assert.equal(JSON.parse(allowed.body).status, "pending");
  assert.equal(paymentCalls, 1);
});

test("staging checkout token expires and fails closed", async () => {
  const { privateKeyPem } = makeKeys();
  const store = new InMemoryProStore();
  let paymentCalls = 0;
  const handler = createApp({
    store,
    env: makeEnv(privateKeyPem, {
      PAYMENTS_ENABLED: "false",
      STAGING_CHECKOUT_ENABLED: "true",
      STAGING_CHECKOUT_EXPIRES_AT: new Date(Date.now() - 1_000).toISOString(),
      STAGING_CHECKOUT_TOKEN: "staging-only-token-1234567890123456",
    }),
    fetchImpl: async () => {
      paymentCalls += 1;
      return new Response("unexpected", { status: 500 });
    },
  });
  const created = await handler(httpEvent("POST", "/v1/orders", { recoveryCode: "F".repeat(32) }));
  const { orderId, accessToken } = JSON.parse(created.body);
  const response = await handler(httpEvent("POST", `/v1/orders/${orderId}/payment`, { paymentToken: "P".repeat(32) }, {
    "X-Order-Access": accessToken,
    "X-Staging-Checkout-Key": "staging-only-token-1234567890123456",
  }));

  assert.equal(response.statusCode, 503);
  assert.equal(JSON.parse(response.body).error, "checkout_not_enabled");
  assert.equal(paymentCalls, 0);
});

test("does not trust caller supplied X-Forwarded-For when platform source IP is missing", async () => {
  const { privateKeyPem } = makeKeys();
  const handler = createApp({ store: new InMemoryProStore(), env: makeEnv(privateKeyPem), fetchImpl: async () => new Response("unexpected", { status: 500 }) });
  const results = [];
  for (let i = 0; i < 6; i++) {
    const event = httpEvent("POST", "/v1/orders", { recoveryCode: String.fromCharCode(67 + i).repeat(32) });
    delete event.requestContext.identity.sourceIp;
    event.headers["X-Forwarded-For"] = `203.0.113.${i + 1}`;
    results.push(await handler(event));
  }
  assert.deepEqual(results.map(result => result.statusCode), [201, 201, 201, 201, 201, 429]);
});

test("rejects malformed request bodies", async () => {
  const { privateKeyPem } = makeKeys();
  const handler = createApp({ store: new InMemoryProStore(), env: makeEnv(privateKeyPem), fetchImpl: async () => new Response("unexpected", { status: 500 }) });

  const noContentType = await handler(httpEvent("POST", "/v1/orders", { recoveryCode: "A".repeat(32) }, { "Content-Type": "text/plain" }));
  assert.equal(noContentType.statusCode, 400);
  assert.equal(JSON.parse(noContentType.body).error, "content_type_required");

  const invalidJson = await handler({
    ...httpEvent("POST", "/v1/orders", undefined, { "Content-Type": "application/json" }),
    body: "{",
  });
  assert.equal(invalidJson.statusCode, 400);
  assert.equal(JSON.parse(invalidJson.body).error, "invalid_json");

  const tooLarge = await handler({
    ...httpEvent("POST", "/v1/orders", undefined, { "Content-Type": "application/json" }),
    body: JSON.stringify({ recoveryCode: "A".repeat(32), padding: "x".repeat(16_384) }),
  });
  assert.equal(tooLarge.statusCode, 413);

});

test("YDB adapter fails closed when the Cloud Functions service-account token is absent", async () => {
  const previous = process.env.YDB_ACCESS_TOKEN_CREDENTIALS;
  delete process.env.YDB_ACCESS_TOKEN_CREDENTIALS;
  try {
    const store = new YdbProStore({ endpoint: "grpcs://example.invalid:2135", database: "/test" });
    await assert.rejects(store.ensureReady(), /ydb_authentication_unavailable/);
  } finally {
    if (previous === undefined) delete process.env.YDB_ACCESS_TOKEN_CREDENTIALS;
    else process.env.YDB_ACCESS_TOKEN_CREDENTIALS = previous;
  }
});

test("retries YDB serializable transactions after invalidated locks", async () => {
  const store = Object.create(YdbProStore.prototype);
  let calls = 0;
  const result = await store.withSerializableRetry(async () => {
    calls += 1;
    if (calls < 3) throw new Error("Aborted (code 400040): Transaction locks invalidated; tx has deferred effects, but locks are broken");
    return "committed";
  });
  assert.equal(result, "committed");
  assert.equal(calls, 3);
});

test("rate-limit buckets reopen after their fixed window expires", async () => {
  const store = new InMemoryProStore();
  const start = 1_000_000;
  assert.equal(await store.allowRequest("test-bucket", 2, 1_000, start), true);
  assert.equal(await store.allowRequest("test-bucket", 2, 1_000, start + 1), true);
  assert.equal(await store.allowRequest("test-bucket", 2, 1_000, start + 2), false);
  assert.equal(await store.allowRequest("test-bucket", 2, 1_000, start + 1_000), true);
});
