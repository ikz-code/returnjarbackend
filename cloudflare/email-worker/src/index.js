const encoder = new TextEncoder();
const SHARED_RECIPIENT = "orders";

function bytesToHex(bytes) {
  return Array.from(new Uint8Array(bytes), (value) => value.toString(16).padStart(2, "0")).join("");
}

async function signMessage(secret, timestamp, sender, raw) {
  const key = await crypto.subtle.importKey(
    "raw",
    encoder.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const prefix = encoder.encode(`${timestamp}.${sender}.`);
  const signed = new Uint8Array(prefix.length + raw.length);
  signed.set(prefix);
  signed.set(raw, prefix.length);
  return `v1=${bytesToHex(await crypto.subtle.sign("HMAC", key, signed))}`;
}

function validateRecipient(recipient, expectedDomain) {
  const match = /^([^@]+)@([^@]+)$/.exec((recipient || "").trim());
  if (!match || match[1].toLowerCase() !== SHARED_RECIPIENT
    || match[2].toLowerCase() !== expectedDomain.toLowerCase()) {
    throw new Error("Recipient must be the shared ReturnJar orders address");
  }
}

function normalizeSender(sender) {
  const normalized = (sender || "").trim().toLowerCase();
  if (normalized.length > 254
    || !/^[a-z0-9.!#$%&'*+/=?^`{|}~-]+@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$/.test(normalized)) {
    throw new Error("Forwarding sender is missing or invalid");
  }
  return normalized;
}

export default {
  async email(message, env) {
    try {
      const emailDomain = env.RETURNJAR_EMAIL_DOMAIN || env.EMAIL_DOMAIN;
      const signingKey = env.RETURNJAR_EMAIL_SIGNING_KEY || env.INGEST_SIGNING_KEY;
      const apiUrl = env.RETURNJAR_API_URL || env.BACKEND_URL;
      if (!emailDomain || !signingKey || !apiUrl) {
        throw new Error("ReturnJar email worker is not fully configured");
      }

      validateRecipient(message.to, emailDomain);
      const sender = normalizeSender(message.from);
      const raw = new Uint8Array(await new Response(message.raw).arrayBuffer());
      if (raw.length === 0 || raw.length > 10 * 1024 * 1024) {
        throw new Error("Email is empty or exceeds the 10 MB limit");
      }

      const timestamp = Math.floor(Date.now() / 1000).toString();
      const signature = await signMessage(signingKey, timestamp, sender, raw);
      const apiBase = new URL(apiUrl);
      if (apiBase.protocol !== "https:") {
        throw new Error("ReturnJar backend URL must use HTTPS");
      }

      const response = await fetch(new URL("/api/inbound/email/shared", apiBase), {
        method: "POST",
        headers: {
          "Content-Type": "application/octet-stream",
          "X-Returnjar-Sender": sender,
          "X-Returnjar-Timestamp": timestamp,
          "X-Returnjar-Signature": signature,
        },
        body: raw,
        redirect: "error",
        signal: AbortSignal.timeout(15000),
      });
      if (!response.ok) {
        console.error("ReturnJar API rejected forwarded email", { status: response.status });
        throw new Error(`ReturnJar API rejected the forwarded email (HTTP ${response.status})`);
      }
    } catch (error) {
      console.error(
        "ReturnJar inbound email delivery failed",
        error instanceof Error ? error.message : "unknown error",
      );
      message.setReject("ReturnJar could not process this email. Please try forwarding it again.");
    }
  },
};
