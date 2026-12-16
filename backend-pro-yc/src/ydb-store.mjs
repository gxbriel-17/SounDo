import crypto from "node:crypto";
import ydbSdk from "ydb-sdk";

// ydb-sdk 5.11.1's `import` export points at CommonJS output. Importing named
// exports works on newer Node releases that infer CJS exports, but fails on
// the Node 22 runtime used by Cloud Functions and CI.
const { Driver, TokenAuthService, TypedValues, Types } = ydbSdk;

const SERIALIZABLE_RW = { serializableReadWrite: {} };
const MAX_SERIALIZABLE_RETRIES = 6;

function isRetryableTransactionConflict(error) {
  const details = [error?.message, ...(error?.issues || []).map((issue) => issue?.message)]
    .filter(Boolean)
    .join(" ");
  return /transaction locks invalidated|locks are broken|transaction aborted|aborted \(code 400040\)/i.test(details);
}

/**
 * In-memory transactional store matching YdbProStore semantics for deterministic unit/integration tests.
 */
export class InMemoryProStore {
  constructor() {
    this.orders = new Map();
    this.ordersByRecovery = new Map();
    this.attempts = new Map();
    this.attemptsByPaymentId = new Map();
    this.activeAttempts = new Map(); // order_id -> attempt_id
    this.rateLimits = new Map(); // bucket_key -> { count, windowEndsAt }
  }

  async allowRequest(bucketKey, limit, windowMs, now = Date.now()) {
    for (const [k, v] of this.rateLimits.entries()) {
      if (v.windowEndsAt <= now) this.rateLimits.delete(k);
    }
    const existing = this.rateLimits.get(bucketKey);
    if (!existing || existing.windowEndsAt <= now) {
      this.rateLimits.set(bucketKey, { count: 1, windowEndsAt: now + windowMs });
      return true;
    }
    if (existing.count >= limit) return false;
    existing.count += 1;
    return true;
  }

  async getOrderByRecoveryHash(recoveryHash) {
    const id = this.ordersByRecovery.get(recoveryHash);
    return id ? { ...this.orders.get(id) } : null;
  }

  async getOrderById(id) {
    const row = this.orders.get(id);
    return row ? { ...row } : null;
  }

  async rotateOrderAccess(orderId, accessHash, now = Date.now()) {
    const row = this.orders.get(orderId);
    if (!row) return;
    row.access_token_sha256 = accessHash;
    row.updated_at = now;
  }

  async createOrder({ id, accessTokenSha256, recoveryCodeSha256, now = Date.now() }) {
    if (this.ordersByRecovery.has(recoveryCodeSha256)) {
      throw new Error("duplicate_recovery_code");
    }
    const row = {
      id,
      access_token_sha256: accessTokenSha256,
      recovery_code_sha256: recoveryCodeSha256,
      status: "ready",
      created_at: now,
      updated_at: now,
    };
    this.orders.set(id, row);
    this.ordersByRecovery.set(recoveryCodeSha256, id);
    return { ...row };
  }

  async getLatestAttempt(orderId) {
    const list = [...this.attempts.values()]
      .filter((a) => a.order_id === orderId)
      .sort((a, b) => b.created_at - a.created_at || b.id.localeCompare(a.id));
    return list[0] ? { ...list[0] } : null;
  }

  async getAttemptByPaymentId(paymentId) {
    const id = this.attemptsByPaymentId.get(paymentId);
    return id ? { ...this.attempts.get(id) } : null;
  }

  async createOrReuseActiveAttempt(orderId, now = Date.now()) {
    const activeId = this.activeAttempts.get(orderId);
    if (activeId) {
      return { ...this.attempts.get(activeId) };
    }
    const latest = [...this.attempts.values()]
      .filter((attempt) => attempt.order_id === orderId)
      .sort((a, b) => b.created_at - a.created_at)[0];
    if (latest && (latest.status === "succeeded" || latest.status === "refunded")) {
      return latest;
    }
    const createdAt = Math.max(now, latest ? Number(latest.created_at) + 1 : now);
    const attempt = {
      id: crypto.randomUUID(),
      order_id: orderId,
      idempotence_key: crypto.randomUUID(),
      payment_token_sha256: null,
      payment_id: null,
      status: "creating",
      is_test: null,
      created_at: createdAt,
      updated_at: createdAt,
    };
    this.attempts.set(attempt.id, attempt);
    this.activeAttempts.set(orderId, attempt.id);
    const order = this.orders.get(orderId);
    if (order) {
      order.status = "pending";
      order.updated_at = createdAt;
    }
    return { ...attempt };
  }

  async bindAttemptToken(attemptId, tokenSha256, now = Date.now()) {
    const attempt = this.attempts.get(attemptId);
    if (!attempt) return null;
    if (!attempt.payment_token_sha256) {
      attempt.payment_token_sha256 = tokenSha256;
      attempt.updated_at = now;
    }
    return { ...attempt };
  }

  async saveAttemptPaymentAndOrderStatus({ attemptId, orderId, paymentId, attemptStatus, isTest, orderStatus, now = Date.now() }) {
    const attempt = this.attempts.get(attemptId);
    if (!attempt) return;
    attempt.payment_id = paymentId;
    attempt.status = attemptStatus;
    attempt.is_test = Boolean(isTest);
    attempt.updated_at = now;
    this.attemptsByPaymentId.set(paymentId, attemptId);

    const order = this.orders.get(orderId);
    if (order) {
      order.status = orderStatus;
      order.updated_at = now;
    }
    if (orderStatus === "succeeded" || orderStatus === "canceled" || orderStatus === "refunded") {
      if (this.activeAttempts.get(orderId) === attemptId) {
        this.activeAttempts.delete(orderId);
      }
    }
  }

  async attachPaymentIdToInflightAttempt(attemptId, paymentId, now = Date.now()) {
    const attempt = this.attempts.get(attemptId);
    if (!attempt || attempt.payment_id) return false;
    attempt.payment_id = paymentId;
    attempt.updated_at = now;
    this.attemptsByPaymentId.set(paymentId, attemptId);
    return true;
  }

  async rejectAttempt(attemptId, orderId, now = Date.now()) {
    const attempt = this.attempts.get(attemptId);
    if (!attempt || attempt.payment_id) return false;
    attempt.status = "rejected";
    attempt.updated_at = now;
    const order = this.orders.get(orderId);
    if (order && order.status === "pending") {
      order.status = "ready";
      order.updated_at = now;
    }
    if (this.activeAttempts.get(orderId) === attemptId) this.activeAttempts.delete(orderId);
    return true;
  }

  async markAttemptUncertain(attemptId, now = Date.now()) {
    const attempt = this.attempts.get(attemptId);
    if (!attempt || attempt.payment_id || ["rejected", "succeeded", "refunded", "canceled"].includes(attempt.status)) return;
    attempt.status = "uncertain";
    attempt.updated_at = now;
  }

  async markOrderAndAttemptStatus({ attemptId, orderId, attemptStatus, orderStatus, isTest = null, now = Date.now() }) {
    const attempt = this.attempts.get(attemptId);
    if (attempt) {
      attempt.status = attemptStatus;
      if (isTest !== null) attempt.is_test = Boolean(isTest);
      attempt.updated_at = now;
    }
    const order = this.orders.get(orderId);
    if (order) {
      order.status = orderStatus;
      order.updated_at = now;
    }
    if (orderStatus === "succeeded" || orderStatus === "canceled" || orderStatus === "refunded") {
      if (this.activeAttempts.get(orderId) === attemptId) {
        this.activeAttempts.delete(orderId);
      }
    }
  }
}

/**
 * Production YDB Serverless adapter using ydb-sdk and serializable read-write transactions.
 */
export class YdbProStore {
  constructor({ endpoint, database }) {
    this.endpoint = endpoint;
    this.database = database;
    this.driver = null;
    this.readyPromise = null;
    this.contextToken = null;
    this.lastRateLimitCleanupAt = 0;
    this.rateLimitCleanupPromise = null;
  }

  setContextToken(token) {
    if (typeof token === "string" && token.length > 0 && token !== this.contextToken) {
      this.contextToken = token;
      if (!process.env.YDB_ACCESS_TOKEN_CREDENTIALS) {
        // Recreate driver when Cloud Functions rotates the invocation IAM token.
        const prev = this.driver;
        this.driver = null;
        this.readyPromise = null;
        if (prev) prev.destroy().catch(() => {});
      }
    }
  }

  async ensureReady() {
    if (!this.readyPromise) {
      this.readyPromise = (async () => {
        const accessToken = process.env.YDB_ACCESS_TOKEN_CREDENTIALS || this.contextToken;
        if (!accessToken) throw new Error("ydb_authentication_unavailable");
        const authService = new TokenAuthService(accessToken);
        this.driver = new Driver({
          endpoint: this.endpoint,
          database: this.database,
          authService,
        });
        const ok = await this.driver.ready(10_000);
        if (!ok) throw new Error("ydb_driver_not_ready");
      })();
    }
    await this.readyPromise;
    return this.driver;
  }

  async withSession(fn) {
    const driver = await this.ensureReady();
    return await driver.tableClient.withSessionRetry(fn);
  }

  async withSerializableRetry(operation) {
    for (let attempt = 0; ; attempt += 1) {
      try {
        return await operation();
      } catch (error) {
        if (attempt >= MAX_SERIALIZABLE_RETRIES - 1 || !isRetryableTransactionConflict(error)) throw error;
        const backoffMs = 20 * (2 ** attempt) + Math.floor(Math.random() * 30);
        await new Promise((resolve) => setTimeout(resolve, backoffMs));
      }
    }
  }

  async allowRequest(bucketKey, limit, windowMs, now = Date.now()) {
    await this.cleanupExpiredRateLimits(now);
    return await this.withSerializableRetry(() => this.withSession(async (session) => {
      const selectQ = `
        DECLARE $bucket AS Utf8;
        SELECT request_count, window_ends_at FROM pro_request_limits WHERE bucket_key = $bucket;
      `;
      const res = await session.executeQuery(selectQ, { $bucket: TypedValues.utf8(bucketKey) }, { beginTx: SERIALIZABLE_RW });
      const txId = res.txMeta?.id;
      const rows = rowsToObjects(res.resultSets?.[0]);
      const existing = rows[0];
      if (!existing || Number(existing.window_ends_at) <= now) {
        const upsertQ = `
          DECLARE $bucket AS Utf8;
          DECLARE $cnt AS Int64;
          DECLARE $ends AS Int64;
        DECLARE $expireAt AS Uint64;
        UPSERT INTO pro_request_limits (bucket_key, request_count, window_ends_at, expire_at)
        VALUES ($bucket, $cnt, $ends, $expireAt);
        `;
        await session.executeQuery(
          upsertQ,
          {
            $bucket: TypedValues.utf8(bucketKey),
            $cnt: TypedValues.int64(1),
            $ends: TypedValues.int64(now + windowMs),
            $expireAt: TypedValues.uint64(now + windowMs + 15 * 60_000),
          },
          { txId, commitTx: true },
        );
        return true;
      }
      const nextCount = Number(existing.request_count) + 1;
      if (Number(existing.request_count) >= limit) {
        await session.commitTransaction({ txId });
        return false;
      }
      const updateQ = `
        DECLARE $bucket AS Utf8;
        DECLARE $cnt AS Int64;
        DECLARE $ends AS Int64;
        DECLARE $expireAt AS Uint64;
        UPDATE pro_request_limits SET request_count = $cnt, window_ends_at = $ends, expire_at = $expireAt
        WHERE bucket_key = $bucket;
      `;
      await session.executeQuery(
        updateQ,
        {
          $bucket: TypedValues.utf8(bucketKey),
          $cnt: TypedValues.int64(nextCount),
          $ends: TypedValues.int64(Number(existing.window_ends_at)),
          $expireAt: TypedValues.uint64(Number(existing.window_ends_at) + 15 * 60_000),
        },
        { txId, commitTx: true },
      );
      return true;
    }));
  }

  async cleanupExpiredRateLimits(now = Date.now()) {
    const cleanupIntervalMs = 60_000;
    if (now - this.lastRateLimitCleanupAt < cleanupIntervalMs) return;
    if (this.rateLimitCleanupPromise) return await this.rateLimitCleanupPromise;

    this.rateLimitCleanupPromise = this.withSession(async (session) => {
      const q = `
        DECLARE $now AS Uint64;
        $expired = (
          SELECT bucket_key
          FROM pro_request_limits VIEW pro_limits_expiry_idx
          WHERE expire_at <= $now
          LIMIT 100
        );
        DELETE FROM pro_request_limits ON SELECT bucket_key FROM $expired;
      `;
      await session.executeQuery(q, { $now: TypedValues.uint64(now) });
    });
    try {
      await this.rateLimitCleanupPromise;
      this.lastRateLimitCleanupAt = now;
    } finally {
      this.rateLimitCleanupPromise = null;
    }
  }

  async getOrderByRecoveryHash(recoveryHash) {
    return await this.withSession(async (session) => {
      const q = `
        DECLARE $hash AS Utf8;
        SELECT id, access_token_sha256, recovery_code_sha256, status, created_at, updated_at
        FROM pro_orders VIEW pro_orders_recovery_idx
        WHERE recovery_code_sha256 = $hash LIMIT 1;
      `;
      const res = await session.executeQuery(q, { $hash: TypedValues.utf8(recoveryHash) });
      return rowsToObjects(res.resultSets?.[0])[0] || null;
    });
  }

  async getOrderById(id) {
    return await this.withSession(async (session) => {
      const q = `
        DECLARE $id AS Utf8;
        SELECT id, access_token_sha256, recovery_code_sha256, status, created_at, updated_at
        FROM pro_orders WHERE id = $id LIMIT 1;
      `;
      const res = await session.executeQuery(q, { $id: TypedValues.utf8(id) });
      return rowsToObjects(res.resultSets?.[0])[0] || null;
    });
  }

  async rotateOrderAccess(orderId, accessHash, now = Date.now()) {
    await this.withSession(async (session) => {
      const q = `
        DECLARE $id AS Utf8;
        DECLARE $access AS Utf8;
        DECLARE $now AS Int64;
        UPDATE pro_orders SET access_token_sha256 = $access, updated_at = $now WHERE id = $id;
      `;
      await session.executeQuery(q, {
        $id: TypedValues.utf8(orderId),
        $access: TypedValues.utf8(accessHash),
        $now: TypedValues.int64(now),
      });
    });
  }

  async createOrder({ id, accessTokenSha256, recoveryCodeSha256, now = Date.now() }) {
    await this.withSession(async (session) => {
      const q = `
        DECLARE $id AS Utf8;
        DECLARE $access AS Utf8;
        DECLARE $recovery AS Utf8;
        DECLARE $now AS Int64;
        INSERT INTO pro_orders (id, access_token_sha256, recovery_code_sha256, status, created_at, updated_at)
        VALUES ($id, $access, $recovery, "ready", $now, $now);
      `;
      await session.executeQuery(q, {
        $id: TypedValues.utf8(id),
        $access: TypedValues.utf8(accessTokenSha256),
        $recovery: TypedValues.utf8(recoveryCodeSha256),
        $now: TypedValues.int64(now),
      });
    });
    return { id, access_token_sha256: accessTokenSha256, recovery_code_sha256: recoveryCodeSha256, status: "ready", created_at: now, updated_at: now };
  }

  async getLatestAttempt(orderId) {
    return await this.withSession(async (session) => {
      const q = `
        DECLARE $orderId AS Utf8;
        SELECT id, order_id, idempotence_key, payment_token_sha256, payment_id, status, is_test, created_at, updated_at
        FROM pro_payment_attempts VIEW pro_attempts_order_idx
        WHERE order_id = $orderId
        ORDER BY created_at DESC, id DESC LIMIT 1;
      `;
      const res = await session.executeQuery(q, { $orderId: TypedValues.utf8(orderId) });
      return rowsToObjects(res.resultSets?.[0])[0] || null;
    });
  }

  async getAttemptByPaymentId(paymentId) {
    return await this.withSession(async (session) => {
      const q = `
        DECLARE $pid AS Utf8;
        SELECT id, order_id, idempotence_key, payment_token_sha256, payment_id, status, is_test, created_at, updated_at
        FROM pro_payment_attempts VIEW pro_attempts_payment_idx
        WHERE payment_id = $pid LIMIT 1;
      `;
      const res = await session.executeQuery(q, { $pid: TypedValues.utf8(paymentId) });
      return rowsToObjects(res.resultSets?.[0])[0] || null;
    });
  }

  async createOrReuseActiveAttempt(orderId, now = Date.now()) {
    return await this.withSerializableRetry(() => this.withSession(async (session) => {
      const qActive = `
        DECLARE $orderId AS Utf8;
        SELECT attempt_id FROM pro_active_attempts WHERE order_id = $orderId LIMIT 1;
      `;
      const res = await session.executeQuery(qActive, { $orderId: TypedValues.utf8(orderId) }, { beginTx: SERIALIZABLE_RW });
      const txId = res.txMeta?.id;
      const active = rowsToObjects(res.resultSets?.[0])[0];
      if (active?.attempt_id) {
        const qAttempt = `
          DECLARE $aid AS Utf8;
          SELECT id, order_id, idempotence_key, payment_token_sha256, payment_id, status, is_test, created_at, updated_at
          FROM pro_payment_attempts WHERE id = $aid LIMIT 1;
        `;
        const aRes = await session.executeQuery(qAttempt, { $aid: TypedValues.utf8(active.attempt_id) }, { txId, commitTx: true });
        return rowsToObjects(aRes.resultSets?.[0])[0];
      }

      const latestQ = `
        DECLARE $orderId AS Utf8;
        SELECT created_at FROM pro_payment_attempts VIEW pro_attempts_order_idx
        WHERE order_id = $orderId ORDER BY created_at DESC, id DESC LIMIT 1;
      `;
      const latestRes = await session.executeQuery(latestQ, { $orderId: TypedValues.utf8(orderId) }, { txId });
      const latestCreatedAt = rowsToObjects(latestRes.resultSets?.[0])[0]?.created_at;
      const createdAt = Math.max(now, latestCreatedAt == null ? now : Number(latestCreatedAt) + 1);
      const attempt = {
        id: crypto.randomUUID(),
        order_id: orderId,
        idempotence_key: crypto.randomUUID(),
        payment_token_sha256: null,
        payment_id: null,
        status: "creating",
        is_test: null,
        created_at: createdAt,
        updated_at: createdAt,
      };
      const qInsert = `
        DECLARE $id AS Utf8;
        DECLARE $orderId AS Utf8;
        DECLARE $idem AS Utf8;
        DECLARE $now AS Int64;
        INSERT INTO pro_payment_attempts (id, order_id, idempotence_key, payment_token_sha256, payment_id, status, is_test, created_at, updated_at)
        VALUES ($id, $orderId, $idem, NULL, NULL, "creating", NULL, $now, $now);
        INSERT INTO pro_active_attempts (order_id, attempt_id, updated_at) VALUES ($orderId, $id, $now);
        UPDATE pro_orders SET status = "pending", updated_at = $now WHERE id = $orderId;
      `;
      await session.executeQuery(
        qInsert,
        {
          $id: TypedValues.utf8(attempt.id),
          $orderId: TypedValues.utf8(orderId),
          $idem: TypedValues.utf8(attempt.idempotence_key),
          $now: TypedValues.int64(createdAt),
        },
        { txId, commitTx: true },
      );
      return attempt;
    }));
  }

  async bindAttemptToken(attemptId, tokenSha256, now = Date.now()) {
    return await this.withSession(async (session) => {
      const q = `
        DECLARE $aid AS Utf8;
        DECLARE $thash AS Utf8;
        DECLARE $now AS Int64;
        UPDATE pro_payment_attempts SET payment_token_sha256 = $thash, updated_at = $now
        WHERE id = $aid AND payment_token_sha256 IS NULL;
        SELECT id, order_id, idempotence_key, payment_token_sha256, payment_id, status, is_test, created_at, updated_at
        FROM pro_payment_attempts WHERE id = $aid LIMIT 1;
      `;
      const res = await session.executeQuery(q, {
        $aid: TypedValues.utf8(attemptId),
        $thash: TypedValues.utf8(tokenSha256),
        $now: TypedValues.int64(now),
      });
      return rowsToObjects(res.resultSets?.[0])[0] || null;
    });
  }

  async saveAttemptPaymentAndOrderStatus({ attemptId, orderId, paymentId, attemptStatus, isTest, orderStatus, now = Date.now() }) {
    await this.withSession(async (session) => {
      const isTerminal = orderStatus === "succeeded" || orderStatus === "canceled" || orderStatus === "refunded";
      const q = `
        DECLARE $aid AS Utf8;
        DECLARE $oid AS Utf8;
        DECLARE $pid AS Utf8;
        DECLARE $ast AS Utf8;
        DECLARE $ost AS Utf8;
        DECLARE $test AS Bool;
        DECLARE $now AS Int64;
        UPDATE pro_payment_attempts SET payment_id = $pid, status = $ast, is_test = $test, updated_at = $now WHERE id = $aid;
        UPDATE pro_orders SET status = $ost, updated_at = $now WHERE id = $oid;
        ${isTerminal ? "DELETE FROM pro_active_attempts WHERE order_id = $oid AND attempt_id = $aid;" : ""}
      `;
      await session.executeQuery(q, {
        $aid: TypedValues.utf8(attemptId),
        $oid: TypedValues.utf8(orderId),
        $pid: TypedValues.utf8(paymentId),
        $ast: TypedValues.utf8(attemptStatus),
        $ost: TypedValues.utf8(orderStatus),
        $test: TypedValues.bool(Boolean(isTest)),
        $now: TypedValues.int64(now),
      });
    });
  }

  async rejectAttempt(attemptId, orderId, now = Date.now()) {
    return await this.withSerializableRetry(() => this.withSession(async (session) => {
      const selectQ = `
        DECLARE $aid AS Utf8;
        SELECT order_id, payment_id, status FROM pro_payment_attempts WHERE id = $aid LIMIT 1;
      `;
      const selected = await session.executeQuery(selectQ, { $aid: TypedValues.utf8(attemptId) }, { beginTx: SERIALIZABLE_RW });
      const txId = selected.txMeta?.id;
      const attempt = rowsToObjects(selected.resultSets?.[0])[0];
      if (!attempt || attempt.payment_id || attempt.order_id !== orderId || !["creating", "uncertain"].includes(attempt.status)) {
        await session.commitTransaction({ txId });
        return false;
      }
      const updateQ = `
        DECLARE $aid AS Utf8;
        DECLARE $oid AS Utf8;
        DECLARE $now AS Int64;
        DECLARE $allowed AS List<Utf8>;
        UPDATE pro_payment_attempts SET status = "rejected", updated_at = $now
        WHERE id = $aid AND payment_id IS NULL AND status IN $allowed;
        UPDATE pro_orders SET status = "ready", updated_at = $now WHERE id = $oid AND status = "pending";
        DELETE FROM pro_active_attempts WHERE order_id = $oid AND attempt_id = $aid;
      `;
      await session.executeQuery(updateQ, {
        $aid: TypedValues.utf8(attemptId),
        $oid: TypedValues.utf8(orderId),
        $now: TypedValues.int64(now),
        $allowed: TypedValues.list(Types.UTF8, ["creating", "uncertain"]),
      }, { txId, commitTx: true });
      return true;
    }));
  }

  async markAttemptUncertain(attemptId, now = Date.now()) {
    await this.withSession(async (session) => {
      const q = `
        DECLARE $aid AS Utf8;
        DECLARE $now AS Int64;
        UPDATE pro_payment_attempts SET status = "uncertain", updated_at = $now
        WHERE id = $aid AND payment_id IS NULL AND status IN ("creating", "uncertain");
      `;
      await session.executeQuery(q, {
        $aid: TypedValues.utf8(attemptId),
        $now: TypedValues.int64(now),
      });
    });
  }

  async attachPaymentIdToInflightAttempt(attemptId, paymentId, now = Date.now()) {
    return await this.withSerializableRetry(() => this.withSession(async (session) => {
      const q = `
        DECLARE $aid AS Utf8;
        DECLARE $pid AS Utf8;
        DECLARE $now AS Int64;
        DECLARE $allowed AS List<Utf8>;
        UPDATE pro_payment_attempts SET payment_id = $pid, updated_at = $now
        WHERE id = $aid AND payment_id IS NULL AND status IN $allowed;
        SELECT payment_id FROM pro_payment_attempts WHERE id = $aid LIMIT 1;
      `;
      const res = await session.executeQuery(q, {
        $aid: TypedValues.utf8(attemptId),
        $pid: TypedValues.utf8(paymentId),
        $now: TypedValues.int64(now),
        $allowed: TypedValues.list(Types.UTF8, ["creating", "pending", "uncertain"]),
      });
      return rowsToObjects(res.resultSets?.[0])[0]?.payment_id === paymentId;
    }));
  }

  async markOrderAndAttemptStatus({ attemptId, orderId, attemptStatus, orderStatus, isTest = null, now = Date.now() }) {
    await this.withSession(async (session) => {
      const isTerminal = orderStatus === "succeeded" || orderStatus === "canceled" || orderStatus === "refunded";
      const q = `
        DECLARE $aid AS Utf8;
        DECLARE $oid AS Utf8;
        DECLARE $ast AS Utf8;
        DECLARE $ost AS Utf8;
        DECLARE $now AS Int64;
        ${isTest !== null ? "DECLARE $test AS Bool; UPDATE pro_payment_attempts SET status = $ast, is_test = $test, updated_at = $now WHERE id = $aid;" : "UPDATE pro_payment_attempts SET status = $ast, updated_at = $now WHERE id = $aid;"}
        UPDATE pro_orders SET status = $ost, updated_at = $now WHERE id = $oid;
        ${isTerminal ? "DELETE FROM pro_active_attempts WHERE order_id = $oid AND attempt_id = $aid;" : ""}
      `;
      const params = {
        $aid: TypedValues.utf8(attemptId),
        $oid: TypedValues.utf8(orderId),
        $ast: TypedValues.utf8(attemptStatus),
        $ost: TypedValues.utf8(orderStatus),
        $now: TypedValues.int64(now),
      };
      if (isTest !== null) params.$test = TypedValues.bool(Boolean(isTest));
      await session.executeQuery(q, params);
    });
  }
}

function rowsToObjects(resultSet) {
  if (!resultSet?.rows?.length || !resultSet?.columns?.length) return [];
  const cols = resultSet.columns.map((c) => c.name);
  return resultSet.rows.map((row) => {
    const obj = {};
    row.items?.forEach((val, idx) => {
      obj[cols[idx]] = extractTypedValue(val);
    });
    return obj;
  });
}

function extractTypedValue(val) {
  if (!val || (val.nullFlagValue !== undefined && val.nullFlagValue !== null)) return null;
  if (val.textValue !== undefined && val.textValue !== null) return val.textValue;
  if (val.int64Value !== undefined && val.int64Value !== null) {
    return typeof val.int64Value?.toNumber === "function" ? val.int64Value.toNumber() : Number(val.int64Value);
  }
  if (val.boolValue !== undefined && val.boolValue !== null) return val.boolValue;
  return null;
}
