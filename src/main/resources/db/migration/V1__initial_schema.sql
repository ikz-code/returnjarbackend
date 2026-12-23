CREATE TABLE app_users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email VARCHAR(320) NOT NULL UNIQUE,
    password_hash TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE orders (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    retailer VARCHAR(160) NOT NULL,
    order_number VARCHAR(160),
    ordered_at DATE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX orders_user_order_number_idx ON orders(user_id, order_number);

CREATE TABLE returns (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id UUID NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    item_name VARCHAR(240) NOT NULL,
    return_deadline DATE,
    status VARCHAR(32) NOT NULL DEFAULT 'TO_RETURN',
    item_value NUMERIC CHECK (item_value IS NULL OR item_value >= 0),
    refund_amount NUMERIC CHECK (refund_amount IS NULL OR refund_amount >= 0),
    refund_received_at TIMESTAMPTZ,
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE return_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    return_id UUID NOT NULL REFERENCES returns(id) ON DELETE CASCADE,
    event_type VARCHAR(64) NOT NULL,
    event_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    details JSONB NOT NULL DEFAULT '{}'::jsonb
);
CREATE INDEX return_events_return_event_at_idx ON return_events(return_id, event_at);

CREATE TABLE email_imports (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    source VARCHAR(64) NOT NULL,
    provider_message_id VARCHAR(320),
    status VARCHAR(32) NOT NULL DEFAULT 'RECEIVED',
    parsed_data JSONB NOT NULL DEFAULT '{}'::jsonb,
    received_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX email_imports_user_created_at_idx ON email_imports(user_id, created_at DESC);
