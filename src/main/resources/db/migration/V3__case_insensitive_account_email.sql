-- Enforce one account per normalized email address, regardless of letter case or surrounding spaces.
-- Fail safely instead of merging or deleting existing customer accounts if legacy duplicates exist.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM app_users
        GROUP BY lower(btrim(email))
        HAVING count(*) > 1
    ) THEN
        RAISE EXCEPTION
            'Duplicate normalized email addresses exist in app_users; reconcile those accounts before applying this migration';
    END IF;
END
$$;

CREATE UNIQUE INDEX IF NOT EXISTS uq_app_users_normalized_email
    ON app_users (lower(btrim(email)));
