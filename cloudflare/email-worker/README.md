# ReturnJar inbound email worker

This Cloudflare Email Worker delivers messages addressed to a customer's private
ReturnJar alias to the existing signed Spring Boot endpoint. It does not access
or connect to the customer's Gmail or other mailbox.

## Required Worker settings

Set these in the Cloudflare Worker environment:

- `RETURNJAR_API_URL`: HTTPS base URL of the deployed ReturnJar backend.
- `RETURNJAR_EMAIL_DOMAIN`: the domain used by per-account aliases (for example,
  `returnjar.com`).
- `RETURNJAR_EMAIL_SIGNING_KEY`: the same high-entropy secret configured as
  backend `RETURNS_EMAIL_SIGNING_KEY`.

Set backend `RETURNS_EMAIL_DOMAIN` to the same domain. Keep the signing key
secret on both sides; never commit it to this repository.

## Routing

Deploy this Worker, then create a Cloudflare Email Routing rule for the
ReturnJar alias domain that routes matching recipients to this Email Worker.
The recipient local part is passed as the account alias to
`POST /api/inbound/email/{alias}`.

Do not leave a competing catch-all forward-to-Gmail rule as the production
destination for customer aliases. The current Gmail catch-all may remain only
as a temporary test route until the Email Worker is deployed and verified.

## Delivery and safety

The Worker sends the original RFC 822 message bytes over HTTPS and signs
`timestamp + "." + alias + "." + rawMessage` using HMAC-SHA256. It sends the
timestamp and `v1=<hex digest>` headers expected by the backend. The backend
checks the signature, alias, and five-minute clock window, then creates a
deduplicated import draft. The shopper must review and approve the draft before
a return is saved.

Messages that cannot be delivered are rejected by Email Routing and a
privacy-safe error is logged without message content.
