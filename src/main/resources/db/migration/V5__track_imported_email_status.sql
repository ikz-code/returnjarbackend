ALTER TABLE email_import_items
    ADD COLUMN IF NOT EXISTS detected_status VARCHAR(32);

ALTER TABLE email_import_items
    ADD CONSTRAINT ck_email_import_items_detected_status
    CHECK (detected_status IS NULL OR detected_status IN ('TO_RETURN', 'REFUND_PENDING', 'COMPLETED'));
