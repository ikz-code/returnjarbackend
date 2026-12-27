# ReturnJar shared inbound email worker

Every ReturnJar customer forwards retailer order, return, and refund messages to
one shared address: `forwardorders@returnjar.com` (or the same local part on
the configured ReturnJar email domain).

The Worker uses the SMTP envelope sender (`message.from`) as the forwarding
customer identity. It does not use the retailer's RFC 822 `From:` header for
account matching. The backend normalizes that sender and matches it to one
existing ReturnJar account email. If no exact account match exists, the message
is rejected; it is never assigned to a guessed account.

## Required Worker settings

- `RETURNJAR_API_URL`: HTTPS base URL of the deployed ReturnJar backend. The live Worker currently uses the compatible legacy name `BACKEND_URL`.
- `RETURNJAR_EMAIL_DOMAIN`: `returnjar.com`. The live Worker currently uses the compatible legacy name `EMAIL_DOMAIN`.
- `RETURNJAR_EMAIL_SIGNING_KEY`: same high-entropy secret as backend
  `RETURNS_EMAIL_SIGNING_KEY`. The live Worker currently uses the compatible legacy secret name `INGEST_SIGNING_KEY`.

The Worker accepts either the canonical `RETURNJAR_*` names or these existing
production names, so deploying this code does not require reading, rotating, or
recreating the existing signing secret.

Keep the signing key secret on both sides; never commit it to this repository.

## Routing

Configure Cloudflare Email Routing to this Email Worker. The shared recipient
`forwardorders@returnjar.com` is ingested into ReturnJar. The existing
`orders@returnjar.com` address continues forwarding to the configured
`GMAIL_FORWARD_TO` destination for backward compatibility; it is not used for
ReturnJar account matching. The Worker posts shared-address mail to
`POST /api/inbound/email/shared` and signs the timestamp, normalized SMTP
envelope sender, and raw RFC 822 message with HMAC-SHA256.

The backend validates the signature and sender, creates a deduplicated review
draft under the matching account, and requires the shopper to approve it before
a return is saved.

## Forwarding requirement

The forwarding provider must preserve the customer's email address as the SMTP
envelope sender. Some forwarding services rewrite that address (for example,
with SRS or a service-owned sender); those messages cannot be safely attributed
to a ReturnJar account and are rejected rather than cross-assigned. Verify this
with a real Gmail-forwarded test message before enabling the route for all users.
