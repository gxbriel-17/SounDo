PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS pro_orders (
    id TEXT PRIMARY KEY,
    access_token_sha256 TEXT NOT NULL,
    recovery_code_sha256 TEXT NOT NULL UNIQUE,
    status TEXT NOT NULL CHECK (status IN ('ready', 'pending', 'succeeded', 'canceled', 'refunded')),
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS pro_orders_updated_at ON pro_orders(updated_at);

CREATE TABLE IF NOT EXISTS pro_payment_attempts (
    id TEXT PRIMARY KEY,
    order_id TEXT NOT NULL REFERENCES pro_orders(id),
    idempotence_key TEXT NOT NULL UNIQUE,
    payment_token_sha256 TEXT,
    payment_id TEXT UNIQUE,
    status TEXT NOT NULL CHECK (status IN ('creating', 'pending', 'succeeded', 'canceled', 'refunded')),
    is_test INTEGER,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS pro_attempts_order_created ON pro_payment_attempts(order_id, created_at DESC);
CREATE UNIQUE INDEX IF NOT EXISTS pro_one_active_attempt_per_order
    ON pro_payment_attempts(order_id) WHERE status IN ('creating', 'pending');

CREATE TABLE IF NOT EXISTS pro_request_limits (
    bucket_key TEXT PRIMARY KEY,
    request_count INTEGER NOT NULL,
    window_ends_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS pro_request_limits_expiry ON pro_request_limits(window_ends_at);
