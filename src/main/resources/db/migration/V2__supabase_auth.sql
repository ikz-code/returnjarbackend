-- Supabase Auth owns credentials and user identity. The application profile
-- mirrors the Auth user ID/email; passwords are never stored in public tables.
ALTER TABLE public.app_users
    ALTER COLUMN password_hash DROP NOT NULL;

ALTER TABLE public.app_users
    ADD CONSTRAINT app_users_auth_user_fk
    FOREIGN KEY (id) REFERENCES auth.users(id) ON DELETE CASCADE;

CREATE OR REPLACE FUNCTION public.sync_app_user_from_auth()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
    IF NEW.email IS NOT NULL THEN
        INSERT INTO public.app_users (id, email)
        VALUES (NEW.id, lower(NEW.email))
        ON CONFLICT (id) DO UPDATE
            SET email = EXCLUDED.email;
    END IF;
    RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION public.sync_app_user_from_auth() FROM PUBLIC, anon, authenticated;

CREATE TRIGGER sync_app_user_after_auth_insert
    AFTER INSERT ON auth.users
    FOR EACH ROW EXECUTE FUNCTION public.sync_app_user_from_auth();

CREATE TRIGGER sync_app_user_after_auth_email_update
    AFTER UPDATE OF email ON auth.users
    FOR EACH ROW EXECUTE FUNCTION public.sync_app_user_from_auth();

-- All application data is accessed through the trusted Java API. Browser roles
-- receive no direct table grants; RLS is enabled as defense in depth.
ALTER TABLE public.app_users ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.orders ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.tracked_returns ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.return_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.email_inboxes ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.email_imports ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.email_import_items ENABLE ROW LEVEL SECURITY;

REVOKE ALL ON TABLE
    public.app_users,
    public.orders,
    public.tracked_returns,
    public.return_events,
    public.email_inboxes,
    public.email_imports,
    public.email_import_items
FROM anon, authenticated;
