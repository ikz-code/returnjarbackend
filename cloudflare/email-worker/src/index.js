const encoder = new TextEncoder();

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
    try {
      if (!env.RETURNJAR_EMAIL_DOMAIN || !env.RETURNJAR_EMAIL_SIGNING_KEY || !env.RETURNJAR_API_URL) {
        throw new Error("ReturnJar email worker is not fully configured");
      }

      const expectedRecipient = `forwardorders@${env.RETURNJAR_EMAIL_DOMAIN}`.toLowerCase();
      if ((message.to || "").trim().toLowerCase() !== expectedRecipient) {
        throw new Error("Recipient does not match the shared ReturnJar forwarding address");
      }
      const sender = normalizeSender(message.from);
      const raw = new Uint8Array(await new Response(message.raw).arrayBuffer());
      if (raw.length === 0 || raw.length > 10 * 1024 * 1024) {
        throw new Error("Email is empty or exceeds the 10 MB limit");
      }

      const timestamp = Math.floor(Date.now() / 1000).toString();
      const signature = await signMessage(env.RETURNJAR_EMAIL_SIGNING_KEY, timestamp, sender, raw);
      const apiBase = new URL(env.RETURNJAR_API_URL);
      if (apiBase.protocol !== "https:") {
        throw new Error("RETURNJAR_API_URL must use HTTPS");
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
        throw new Error(`ReturnJar API rejected the forwarded email (HTTP ${response.status})`);
      }
    } catch (error) {
      console.error("ReturnJar inbound email delivery failed", error);
      message.setReject("ReturnJar could not process this email. Please check that your forwarding email matches your ReturnJar sign-in email.");
    }
  },
};
