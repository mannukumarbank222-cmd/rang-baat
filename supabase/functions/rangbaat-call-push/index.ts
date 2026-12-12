// Rang Baat v1.5 — "wake the callee" push (NOT deployed yet).
// Free alternative to Firebase Cloud Functions (which need the paid Blaze plan): a Supabase Edge Function.
//
// Setup (one time):
//   1. Firebase console → project "rang-baat" → Project settings → Service accounts → "Generate new private key"
//      (JSON). Store it as a Supabase secret:  supabase secrets set FIREBASE_SA_JSON="$(cat key.json)"
//   2. supabase functions deploy rangbaat-call-push --no-verify-jwt   (we verify the *Firebase* ID token ourselves)
//   3. Put the function URL in app Config.PUSH_URL, e.g. https://<project-ref>.supabase.co/functions/v1/rangbaat-call-push
//
// Request (from the caller's app):  POST {callId}  with header  Authorization: Bearer <Firebase ID token>
// It checks the caller really owns the ringing call, reads the callee's users/{uid}.fcm token and sends a
// high-priority FCM data message {type:"call", callId} that starts the ringing service on the callee's phone.
import { createRemoteJWKSet, jwtVerify, SignJWT, importPKCS8 } from "https://deno.land/x/jose@v4.15.4/index.ts";

const PROJECT = "rang-baat";
const JWKS = createRemoteJWKSet(new URL(
  "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"));

let cached: { token: string; exp: number } | null = null;
async function googleToken(): Promise<string> {
  if (cached && cached.exp > Date.now() / 1000 + 60) return cached.token;
  const sa = JSON.parse(Deno.env.get("FIREBASE_SA_JSON")!);
  const key = await importPKCS8(sa.private_key, "RS256");
  const now = Math.floor(Date.now() / 1000);
  const assertion = await new SignJWT({
    scope: "https://www.googleapis.com/auth/firebase.messaging https://www.googleapis.com/auth/datastore",
  }).setProtectedHeader({ alg: "RS256", typ: "JWT" }).setIssuer(sa.client_email)
    .setAudience("https://oauth2.googleapis.com/token").setIssuedAt(now).setExpirationTime(now + 3600).sign(key);
  const r = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion }),
  });
  const j = await r.json();
  cached = { token: j.access_token, exp: now + (j.expires_in ?? 3600) };
  return cached.token;
}

async function getDoc(path: string, tok: string) {
  const r = await fetch(`https://firestore.googleapis.com/v1/projects/${PROJECT}/databases/(default)/documents/${path}`,
    { headers: { Authorization: `Bearer ${tok}` } });
  return r.ok ? (await r.json()).fields ?? {} : null;
}

Deno.serve(async (req) => {
  try {
    const idTok = (req.headers.get("Authorization") ?? "").replace(/^Bearer\s+/i, "");
    const { payload } = await jwtVerify(idTok, JWKS, {
      issuer: `https://securetoken.google.com/${PROJECT}`, audience: PROJECT,
    });
    const uid = payload.sub as string;
    const { callId } = await req.json();
    if (!callId || !/^[A-Za-z0-9]{10,40}$/.test(callId)) return new Response("bad callId", { status: 400 });
    const tok = await googleToken();
    const call = await getDoc(`calls/${callId}`, tok);
    if (!call || call.caller?.stringValue !== uid || call.status?.stringValue !== "ringing")
      return new Response("not your ringing call", { status: 403 });
    const callee = call.callee?.stringValue;
    const user = await getDoc(`users/${callee}`, tok);
    const fcm = user?.fcm?.stringValue;
    if (!fcm) return new Response("callee has no push token", { status: 404 });
    const r = await fetch(`https://fcm.googleapis.com/v1/projects/${PROJECT}/messages:send`, {
      method: "POST", headers: { Authorization: `Bearer ${tok}`, "Content-Type": "application/json" },
      body: JSON.stringify({ message: { token: fcm, data: { type: "call", callId },
        android: { priority: "HIGH", ttl: "45s" } } }),
    });
    return new Response(await r.text(), { status: r.status });
  } catch (e) {
    return new Response("error: " + (e as Error).message, { status: 401 });
  }
});
