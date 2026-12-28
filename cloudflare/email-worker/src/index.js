const encoder = new TextEncoder();

function bytesToHex(bytes) {
  return Array.from(new Uint8Array(bytes), (value) => value.toString(16).padStart(2, "0")).join("");
}

async function fingerprintSecret(secret) {
  const digest = await crypto.subtle.digest("SHA-256", encoder.encode(secret));
  return bytesToHex(digest).slice(0, 12);
}

async function signMessage(secret, timestamp, sender, raw) {
  const key = await crypto.subtle.importKey(
    "raw",
    encoder.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const prefix = encoder.encode(`${timestamp}.${sender.toLowerCase()}.`);
  const signed = new Uint8Array(prefix.length + raw.length);
  signed.set(prefix);
  signed.set(raw, prefix.length);
  return `v1=${bytesToHex(await crypto.subtle.sign("HMAC", key, signed))}`;
}

function normalizeSender(sender) {
  const normalized = (sender || "").trim().toLowerCase();
  if (normalized.length > 254 || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(normalized)) {
    throw new Error("Forwarding sender is not a valid email address");
  }
  return normalized;
}

export default {
  async email(message, env) {
    let keyFingerprint = "unavailable";
    try {
      // Keep existing production binding names; no secret rotation is required.
      const emailDomain = env.RETURNJAR_EMAIL_DOMAIN || env.EMAIL_DOMAIN;
      const signingKey = env.RETURNJAR_EMAIL_SIGNING_KEY || env.INGEST_SIGNING_KEY;
      const apiUrl = env.RETURNJAR_API_URL || env.BACKEND_URL;
      if (!emailDomain || !signingKey || !apiUrl) {
        throw new Error("ReturnJar email worker is not fully configured");
      }
      keyFingerprint = await fingerprintSecret(signingKey);

      const recipient = (message.to || "").trim().toLowerCase();
      const acceptedRecipients = new Set([
        `forwardorders@${emailDomain}`.toLowerCase(),
        `orders@${emailDomain}`.toLowerCase(), // Backward compatibility during the address transition.
      ]);
      if (!acceptedRecipients.has(recipient)) {
        throw new Error("Recipient does not match a supported ReturnJar forwarding address");
      }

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
          "X-Returnjar-Key-Fingerprint": keyFingerprint,
        },
        body: raw,
        redirect: "error",
        signal: AbortSignal.timeout(15000),
      });
      if (!response.ok) {
        throw new Error(`ReturnJar API rejected the forwarded email (HTTP ${response.status})`);
      }
    } catch (error) {
      console.error("ReturnJar inbound email delivery failed", {
        keyFingerprint,
        error: error instanceof Error ? error.message : String(error),
      });
      message.setReject("ReturnJar could not process this email. Please check that your forwarding email matches your ReturnJar sign-in email.");
    }
  },
};
