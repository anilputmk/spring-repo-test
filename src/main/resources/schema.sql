DROP TABLE IF EXISTS order_events;
DROP TABLE IF EXISTS orders;

CREATE TABLE orders (
    id            BIGSERIAL PRIMARY KEY,
    customer_code VARCHAR(64)  NOT NULL,
    status        VARCHAR(32)  NOT NULL,
    total_cents   BIGINT       NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- Intentionally unindexed filter column used only by the slow report path (red herring).
CREATE TABLE order_events (
    id         BIGSERIAL PRIMARY KEY,
    order_id   BIGINT       NOT NULL REFERENCES orders (id),
    event_type VARCHAR(64)  NOT NULL,
    payload    TEXT         NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
