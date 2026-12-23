-- Additive compatibility layer for the production ReturnJar API.
-- Existing orders, returns, events and email imports remain in place.

ALTER TABLE orders ADD COLUMN IF NOT EXISTS order_reference VARCHAR(160);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS purchased_at DATE;
UPDATE orders
SET order_reference = COALESCE(order_reference, order_number),
    purchased_at = COALESCE(purchased_at, ordered_at)
WHERE order_reference IS NULL OR purchased_at IS NULL;

ALTER TABLE returns ADD COLUMN IF NOT EXISTS user_id UUID REFERENCES app_users(id) ON DELETE CASCADE;
ALTER TABLE returns ADD COLUMN IF NOT EXISTS reason TEXT;
ALTER TABLE returns ADD COLUMN IF NOT EXISTS currency VARCHAR(3) NOT NULL DEFAULT 'USD';
ALTER TABLE returns ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
UPDATE returns r
SET user_id = o.user_id
FROM orders o
WHERE r.order_id = o.id AND r.user_id IS NULL;
ALTER TABLE returns ALTER COLUMN user_id SET NOT NULL;

CREATE OR REPLACE VIEW tracked_returns AS
SELECT id, user_id, order_id, item_name, status, reason, return_deadline,
       refund_amount, currency, version, created_at, updated_at
FROM returns;

ALTER TABLE return_events ADD COLUMN IF NOT EXISTS user_id UUID REFERENCES app_users(id) ON DELETE CASCADE;
ALTER TABLE return_events ADD COLUMN IF NOT EXISTS note TEXT;
ALTER TABLE return_events ADD COLUMN IF NOT EXISTS occurred_at TIMESTAMPTZ;
UPDATE return_events e
SET user_id = o.user_id,
    note = COALESCE(e.note, e.details ->> 'note'),
    occurred_at = COALESCE(e.occurred_at, e.event_at)
FROM returns r
JOIN orders o ON o.id = r.order_id
WHERE e.return_id = r.id
  AND (e.user_id IS NULL OR e.occurred_at IS NULL);
ALTER TABLE return_events ALTER COLUMN user_id SET NOT NULL;
ALTER TABLE return_events ALTER COLUMN occurred_at SET DEFAULT now();
UPDATE return_events SET occurred_at = event_at WHERE occurred_at IS NULL;

ALTER TABLE email_imports ADD COLUMN IF NOT EXISTS source_key VARCHAR(320);
UPDATE email_imports
SET source_key = COALESCE(provider_message_id, id::text)
WHERE source_key IS NULL;
ALTER TABLE email_imports ALTER COLUMN source_key SET NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_email_imports_user_source_key
    ON email_imports (user_id, source, source_key);

CREATE TABLE IF NOT EXISTS email_inboxes (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    alias_address VARCHAR(320) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (user_id)
);

CREATE TABLE IF NOT EXISTS email_import_items (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    import_id UUID NOT NULL REFERENCES email_imports(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    retailer VARCHAR(160) NOT NULL,
    item_name VARCHAR(240),
    order_reference VARCHAR(160),
    return_deadline DATE,
    refund_amount NUMERIC(12, 2),
    currency VARCHAR(3) NOT NULL DEFAULT 'USD',
    confidence DOUBLE PRECISION NOT NULL DEFAULT 0,
    review_state VARCHAR(20) NOT NULL DEFAULT 'REVIEW',
    version BIGINT NOT NULL DEFAULT 0,
    return_id UUID REFERENCES returns(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_email_import_items_review_state
        CHECK (review_state IN ('REVIEW', 'APPROVED', 'REJECTED'))
);
CREATE INDEX IF NOT EXISTS idx_email_import_items_import_created
    ON email_import_items (import_id, created_at);
CREATE INDEX IF NOT EXISTS idx_email_import_items_user
    ON email_import_items (user_id);
