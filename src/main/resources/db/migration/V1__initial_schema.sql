CREATE TABLE app_users (
    id UUID PRIMARY KEY,
    email VARCHAR(320) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE orders (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    retailer VARCHAR(160) NOT NULL,
    order_reference VARCHAR(160),
    purchased_at DATE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX orders_user_order_reference_idx ON orders(user_id, order_reference);

CREATE TABLE tracked_returns (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    order_id UUID NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    item_name VARCHAR(240),
    status VARCHAR(32) NOT NULL CHECK (status IN ('TO_RETURN', 'REFUND_PENDING', 'COMPLETED')),
    reason VARCHAR(500),
    return_deadline DATE,
    refund_amount NUMERIC(12, 2),
    currency CHAR(3) NOT NULL DEFAULT 'USD',
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX tracked_returns_user_status_idx ON tracked_returns(user_id, status);
CREATE INDEX tracked_returns_deadline_idx ON tracked_returns(user_id, return_deadline);

CREATE TABLE return_events (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    return_id UUID NOT NULL REFERENCES tracked_returns(id) ON DELETE CASCADE,
    event_type VARCHAR(32) NOT NULL,
    note VARCHAR(1000),
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX return_events_return_time_idx ON return_events(return_id, occurred_at);

CREATE TABLE email_inboxes (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL UNIQUE REFERENCES app_users(id) ON DELETE CASCADE,
    alias_address VARCHAR(320) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE email_imports (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    source VARCHAR(24) NOT NULL CHECK (source IN ('PASTE', 'EML', 'SCREENSHOT', 'GMAIL', 'FORWARDED')),
    source_key VARCHAR(320),
    status VARCHAR(24) NOT NULL DEFAULT 'REVIEW'
        CHECK (status IN ('REVIEW', 'PARTIAL', 'APPROVED', 'REJECTED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (user_id, source, source_key)
);

CREATE TABLE email_import_items (
    id UUID PRIMARY KEY,
    import_id UUID NOT NULL REFERENCES email_imports(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    retailer VARCHAR(160),
    item_name VARCHAR(240),
    order_reference VARCHAR(160),
    return_deadline DATE,
    refund_amount NUMERIC(12, 2),
    currency CHAR(3) NOT NULL DEFAULT 'USD',
    confidence NUMERIC(4, 3) NOT NULL DEFAULT 0,
    review_state VARCHAR(16) NOT NULL DEFAULT 'REVIEW'
        CHECK (review_state IN ('REVIEW', 'APPROVED', 'REJECTED')),
    return_id UUID REFERENCES tracked_returns(id) ON DELETE SET NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX email_import_items_owner_idx ON email_import_items(user_id, import_id);
