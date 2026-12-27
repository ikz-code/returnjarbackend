# ReturnJar backend

This repository contains backend code only. It is a Java 21 / Spring Boot REST API backed by PostgreSQL; it does not contain frontend assets.

## Local development

Prerequisites: Java 21, Maven 3.9+, PostgreSQL 17, and Tesseract OCR when processing screenshot imports.

Set `RETURNS_DB_URL`, `RETURNS_DB_USERNAME`, and `RETURNS_DB_PASSWORD`. For local HTTP development, also set `RETURNS_SECURE_COOKIE=false`:

```sh
export RETURNS_DB_URL=jdbc:postgresql://localhost:5432/returnjar
export RETURNS_DB_USERNAME=returnjar
export RETURNS_DB_PASSWORD=your-local-database-password
export RETURNS_SECURE_COOKIE=false
mvn spring-boot:run
```

Flyway applies versioned schema migrations at startup. Run tests with:

```sh
mvn test
```

The application exposes session-based account authentication, owner-scoped return tracking and timelines, retailer policy guidance, message/import review, Gmail search for user-selected messages, signed inbound email, and screenshot OCR. Email and screenshot imports are drafts; a shopper must review and approve them before a return is created. Gmail access tokens are supplied by the authenticated client for each request and are not persisted by this service. Gmail search follows every result page for the selected 30- or 60-day window. Selected messages are imported only when they contain return, refund, exchange, or RMA language and the parser identifies an item, order reference, or return deadline. This relevance check is not a retailer allowlist or proof that a sender is trusted; every draft still requires shopper review. The current policy endpoint returns only unverified general guidance, so retailer-specific sources must be curated before those areas are considered production-complete.

## Package layout

- `rest/` maps HTTP requests and responses.
- `service/` contains account, return, import, and integration workflows.
- `data/` owns PostgreSQL queries and repositories.
- `model/` contains shared request, response, and domain records.
- `config/` contains application and security configuration.

Build a backend-only container image with:

```sh
cp .env.example .env
# Set database credentials and a container-reachable RETURNS_DB_URL in .env.
docker build -t returnjar-backend .
docker run --rm --env-file .env -p 8080:8080 returnjar-backend
```

The database must be reachable from the container; `localhost` inside the container is not the host database.

### Optional integrations

Set `RETURNS_EMAIL_DOMAIN=returnjar.com` and `RETURNS_EMAIL_SIGNING_KEY` to enable the shared inbound address `forwardorders@returnjar.com`. The Cloudflare Email Worker signs the timestamp, normalized SMTP envelope sender, and raw message with HMAC-SHA256, then sends `X-Returnjar-Sender`, `X-Returnjar-Timestamp`, and `X-Returnjar-Signature` to `POST /api/inbound/email/shared`. The backend matches the envelope sender to an existing ReturnJar account email; it does not create or expose per-user forwarding aliases. Requests outside the five-minute clock window are rejected. Set `RETURNS_TESSERACT_COMMAND` if the Tesseract executable is not named `tesseract`.

### Password reset email

ReturnJar sends password-reset messages through SMTP. **Brevo is the recommended provider for the current setup** because it supports standard SMTP and has a free allowance suitable for early testing. Reset tokens are random, stored only as SHA-256 hashes, expire after 30 minutes, and can be used once.

Configure these Railway variables (never commit credentials):

- `RETURNS_SMTP_HOST=smtp-relay.brevo.com`
- `RETURNS_SMTP_PORT=587`
- `RETURNS_SMTP_USERNAME=<the exact SMTP Login shown in Brevo>`
- `RETURNS_SMTP_PASSWORD=<Brevo SMTP key, not an API key>`
- `RETURNS_SMTP_AUTH=true`
- `RETURNS_SMTP_STARTTLS=true`
- `RETURNS_SMTP_SSL=false`
- `RETURNS_MAIL_FROM=no-reply@returnjar.com` (only after the sender/domain is verified)
- `RETURNS_PASSWORD_RESET_URL=https://returnjar.com/app/`

In Brevo, authenticate `returnjar.com` under **Senders, Domains & Dedicated IPs** and publish the exact DNS records Brevo provides. Then open **Settings → SMTP & API → SMTP**, generate an SMTP key, and copy the full key securely when it is displayed. Use the exact SMTP Login displayed on that page; depending on account age it may be a generated `@smtp-brevo.com` address rather than the account email. Do not use your Brevo account password or an API key as the SMTP password. See [Brevo's official SMTP setup guide](https://help.brevo.com/hc/en-us/articles/7924908994450-Send-transactional-emails-using-Brevo-SMTP) and [SMTP key guide](https://help.brevo.com/hc/en-us/articles/7959631848850-Create-and-manage-your-SMTP-keys).

Brevo's free allowance is currently 300 emails per day. Provider limits and account activation requirements can change; check the Brevo dashboard for current transactional sending status and usage. SMTP connection, read, and write operations have 10-second timeouts so a provider outage cannot leave the browser request hanging indefinitely.

The browser posts to `POST /api/auth/password-reset`; the reset page submits the token and new password to `POST /api/auth/password-reset/confirm`. Both endpoints require the standard CSRF token. The request endpoint returns the same response whether or not an account exists.

## API outline

- `GET /api/auth/csrf`, `POST /api/auth/register`, `POST /api/auth/login`, `POST /api/auth/logout`, `POST /api/auth/password-reset`, `POST /api/auth/password-reset/confirm`
- `GET /api/dashboard`, `/api/returns`, `/api/returns/{id}`, and `POST /api/returns`; status changes use `PATCH /api/returns/{id}/status`
- `GET /api/policies` and `GET /api/policies/{retailer}`
- `POST /api/imports/paste`, `/api/imports/eml`, `/api/imports/screenshots`, `/api/imports/gmail/search`, `/api/imports/gmail/import`, plus draft review under `/api/imports/{id}`
- Signed inbound mail is accepted at `POST /api/inbound/email/{alias}`

All state-changing browser requests require the CSRF token returned by `/api/auth/csrf`. Return updates require the current version to prevent overwriting another edit. Application queries scope data to the signed-in user. Login accepts form fields `email` and `password`; the API does not accept or persist Gmail access tokens.

## Branch strategy

Use one short-lived branch per independently reviewable change, branched from `main`. Give every work branch a monotonically increasing, three-digit sequence number that is never reused in this repository:

```text
feature/001-backend-services
fix/002-return-deadline-ordering
docs/003-api-setup
```

Choose `feature/`, `fix/`, `docs/`, or `chore/` according to the change, then add the next sequence number and a short kebab-case description. Keep `main` deployable, use pull requests for integration, and delete merged work branches. The branch number identifies work history; it is not a release or API version.

## Product constraints

Return deadlines from email or OCR are unconfirmed candidates until reviewed. Retailer guidance is informational and must not override the deadline shown in an order confirmation. Automated retailer order lookup is out of scope.

## Contribution workflow

All work across ReturnJar repositories uses one shared, project-wide issue and branch sequence. See [docs/BRANCHING.md](docs/BRANCHING.md) before creating an issue, branch, or pull request.
