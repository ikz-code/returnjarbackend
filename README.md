# ReturnJar backend

This repository contains the Java 21 / Spring Boot REST API backed by PostgreSQL.

## Authentication

User registration, email/password sign-in, password recovery, and sign-out are
handled by **Supabase Auth** in the frontend. The API is a stateless OAuth2
resource server: every private request must include
`Authorization: Bearer <Supabase access token>`.

The API validates Supabase JWT signatures against the project's JWKS endpoint,
checks the issuer, the `authenticated` audience and role, and requires a
subject and email claim. It does not trust user-editable metadata for access
control. The authenticated email claim is used only to resolve the matching
application profile; return and import queries remain owner-scoped.

Set these Railway environment variables:

- `SUPABASE_AUTH_ISSUER=https://<project-ref>.supabase.co/auth/v1`
- `SUPABASE_JWKS_URL=https://<project-ref>.supabase.co/auth/v1/.well-known/jwks.json`
- `RETURNJAR_FRONTEND_ORIGIN=https://<your-cloudflare-pages-domain>`
- `RETURNS_DB_URL`, `RETURNS_DB_USERNAME`, and `RETURNS_DB_PASSWORD`

Use the Supabase **publishable** key in the browser client. Never place a
Supabase secret or service-role key in Cloudflare Pages or any other frontend
bundle.

Flyway migration V2 links application profiles to `auth.users`, synchronizes
profile email changes, and enables RLS on application tables. The backend
connects through its trusted database credential; browser clients must not
receive direct table grants. Do not grant the `anon` or `authenticated`
database roles unrestricted access to these tables.

## Local development

Prerequisites: Java 21, Maven 3.9+, PostgreSQL 17, and Tesseract OCR when
processing screenshot imports. For a local Supabase-backed auth flow, configure
the issuer and JWKS URL for the Supabase project and use the corresponding
database connection string.

Run tests with:

```sh
mvn verify
```

Flyway applies versioned schema migrations at startup.

## API outline

- `GET /api/auth/me` — protected current-account endpoint.
- `GET /api/dashboard`, `/api/returns`, `/api/returns/{id}`, and
  `POST /api/returns` — protected, owner-scoped return tracking.
- `GET /api/policies` and `GET /api/policies/{retailer}` — public general
  guidance.
- `/api/imports/**` — protected email and screenshot import/review workflows.
- `POST /api/inbound/email/{alias}` — signed inbound email webhook.
- `GET /api/health` and `GET /api/health/db` — health checks.

The API is stateless and does not issue its own login cookies or CSRF tokens.
The frontend signs out by calling Supabase Auth's sign-out method. Gmail access
tokens are supplied per request and are not persisted by this service.

## Branch strategy

Use one short-lived branch per independently reviewable change, branched from
`main`. Keep `main` deployable and use pull requests for integration.

## Product constraints

Return deadlines from email or OCR are unconfirmed candidates until reviewed.
Retailer guidance is informational and must not override the deadline shown in
an order confirmation. Automated retailer order lookup is out of scope.
