import { test } from "node:test";
import assert from "node:assert/strict";
import { createApp } from "../src/handler.mjs";
import { InMemoryProStore } from "../src/ydb-store.mjs";

test("smart checkout creates one redirect payment without a mobile token", async () => {
  const store = new InMemoryProStore();
  const env = {
    PAYMENTS_ENABLED: "true", YOOKASSA_EXPECT_TEST: "true",
    YOOKASSA_SHOP_ID: "shop", YOOKASSA_SECRET_KEY: "secret",
    PRO_LICENSE_PRIVATE_KEY_PKCS8: "configured", PRO_LICENSE_KEY_ID: "key",
    SMART_PAYMENT_RETURN_URL: "https://example.test/return",
  };
  let payment, calls = 0;
  const fetchImpl = async (url, init) => {
    if (init.method === "POST") {
      calls++;
      const body = JSON.parse(init.body);
      assert.equal(body.payment_token, undefined);
      assert.equal(body.payment_method_data, undefined);
      assert.deepEqual(body.confirmation, { type: "redirect", return_url: env.SMART_PAYMENT_RETURN_URL });
      assert.equal(body.capture, true);
      payment = { id: "22222222-2222-4222-8222-222222222222", status: "pending", paid: false,
        test: true, metadata: body.metadata, confirmation: { confirmation_url: "https://yoomoney.ru/checkout/123" } };
    }
    return new Response(JSON.stringify(payment), { status: 200 });
  };
  const handler = createApp({ store, env, fetchImpl });
  const event = (method, url, body, headers = {}) => ({ httpMethod: method, url,
    headers: { "content-type": "application/json", ...headers }, body: JSON.stringify(body ?? {}),
    requestContext: { identity: { sourceIp: "203.0.113.1" } } });
  const order = JSON.parse((await handler(event("POST", "/v1/orders", { recoveryCode: "A".repeat(32) }))).body);
  const headers = { "x-order-access": order.accessToken };
  const path = "/v1/orders/" + order.orderId;
  const result = JSON.parse((await handler(event("POST", path + "/payment", { smartPayment: true }, headers))).body);
  assert.equal(result.checkoutFlow, "smart");
  assert.equal(result.confirmationUrl, "https://yoomoney.ru/checkout/123");
  await handler(event("POST", path + "/payment", { smartPayment: true }, headers));
  assert.equal(calls, 1);
});

test("smart checkout fails closed for invalid return URLs and mixed requests", async () => {
  const env = {
    PAYMENTS_ENABLED: "true", YOOKASSA_EXPECT_TEST: "true",
    YOOKASSA_SHOP_ID: "shop", YOOKASSA_SECRET_KEY: "secret",
    PRO_LICENSE_PRIVATE_KEY_PKCS8: "configured", PRO_LICENSE_KEY_ID: "key",
    SMART_PAYMENT_RETURN_URL: "http://example.test/return",
  };
  let calls = 0;
  const handler = createApp({ store: new InMemoryProStore(), env, fetchImpl: async () => { calls++; throw Error(); } });
  const event = (method, url, body, access) => ({ httpMethod: method, url,
    headers: { "content-type": "application/json", ...(access ? { "x-order-access": access } : {}) },
    body: JSON.stringify(body), requestContext: { identity: { sourceIp: "203.0.113.20" } } });
  const order = JSON.parse((await handler(event("POST", "/v1/orders", { recoveryCode: "B".repeat(32) }))).body);
  const path = "/v1/orders/" + order.orderId + "/payment";
  assert.equal((await handler(event("POST", path, { smartPayment: true }, order.accessToken))).statusCode, 503);
  env.SMART_PAYMENT_RETURN_URL = "https://example.test/return";
  assert.equal((await handler(event("POST", path, { smartPayment: true, paymentToken: "x".repeat(30) }, order.accessToken))).statusCode, 400);
  assert.equal(calls, 0);
});

test("smart checkout retries an uncertain request with the same idempotency key", async () => {
  const env = {
    PAYMENTS_ENABLED: "true", YOOKASSA_EXPECT_TEST: "true",
    YOOKASSA_SHOP_ID: "shop", YOOKASSA_SECRET_KEY: "secret",
    PRO_LICENSE_PRIVATE_KEY_PKCS8: "configured", PRO_LICENSE_KEY_ID: "key",
    SMART_PAYMENT_RETURN_URL: "https://example.test/return",
  };
  let key, payment, calls = 0;
  const handler = createApp({ store: new InMemoryProStore(), env, fetchImpl: async (url, init) => {
    if (init?.method !== "POST") return Response.json(payment);
    calls++;
    if (!key) { key = init.headers["Idempotence-Key"]; throw new Error("timeout"); }
    assert.equal(init.headers["Idempotence-Key"], key);
    const body = JSON.parse(init.body);
    payment = { id: "33333333-3333-4333-8333-333333333333", status: "pending", paid: false,
      test: true, metadata: body.metadata, confirmation: { confirmation_url: "https://yoomoney.ru/checkout/123" } };
    return Response.json(payment);
  } });
  const event = (method, url, body, access) => ({ httpMethod: method, url,
    headers: { "content-type": "application/json", ...(access ? { "x-order-access": access } : {}) },
    body: JSON.stringify(body), requestContext: { identity: { sourceIp: "203.0.113.21" } } });
  const order = JSON.parse((await handler(event("POST", "/v1/orders", { recoveryCode: "C".repeat(32) }))).body);
  const path = "/v1/orders/" + order.orderId + "/payment";
  assert.equal((await handler(event("POST", path, { smartPayment: true }, order.accessToken))).statusCode, 503);
  const retry = JSON.parse((await handler(event("POST", path, { smartPayment: true }, order.accessToken))).body);
  assert.equal(retry.checkoutFlow, "smart");
  assert.equal(calls, 2);
});
