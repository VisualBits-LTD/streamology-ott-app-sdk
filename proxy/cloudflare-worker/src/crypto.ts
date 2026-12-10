// Web Crypto helpers: PBKDF2 password hashes and HMAC-signed viewer tokens.
const enc = new TextEncoder();

export function b64uEncode(bytes: Uint8Array): string {
  let s = "";
  for (const b of bytes) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

export function b64uDecode(s: string): Uint8Array | null {
  try {
    const bin = atob(s.replace(/-/g, "+").replace(/_/g, "/"));
    return Uint8Array.from(bin, (c) => c.charCodeAt(0));
  } catch {
    return null;
  }
}

// workerd caps PBKDF2 at 100000 iterations.
export const PBKDF2_ITERATIONS = 100000;
const HASH_PREFIX = "pbkdf2-sha256";

async function pbkdf2(password: string, salt: Uint8Array, iterations: number): Promise<Uint8Array> {
  const key = await crypto.subtle.importKey("raw", enc.encode(password), "PBKDF2", false, ["deriveBits"]);
  const bits = await crypto.subtle.deriveBits({ name: "PBKDF2", hash: "SHA-256", salt, iterations }, key, 256);
  return new Uint8Array(bits);
}

/** Format: pbkdf2-sha256$<iterations>$<salt b64url>$<hash b64url> */
export async function hashPassword(password: string, iterations = PBKDF2_ITERATIONS): Promise<string> {
  const salt = crypto.getRandomValues(new Uint8Array(16));
  const hash = await pbkdf2(password, salt, iterations);
  return `${HASH_PREFIX}$${iterations}$${b64uEncode(salt)}$${b64uEncode(hash)}`;
}

export function timingSafeEqual(a: Uint8Array, b: Uint8Array): boolean {
  let diff = a.length ^ b.length;
  const n = Math.max(a.length, b.length);
  for (let i = 0; i < n; i++) diff |= (a[i] ?? 0) ^ (b[i] ?? 0);
  return diff === 0;
}

export async function verifyPassword(password: string, stored: string): Promise<boolean> {
  const [prefix, iterStr, saltStr, hashStr] = stored.split("$");
  const iterations = Number(iterStr);
  const salt = saltStr ? b64uDecode(saltStr) : null;
  const expected = hashStr ? b64uDecode(hashStr) : null;
  if (prefix !== HASH_PREFIX || !Number.isInteger(iterations) || iterations < 1 || iterations > 100000 || !salt || !expected) {
    return false;
  }
  return timingSafeEqual(await pbkdf2(password, salt, iterations), expected);
}

async function hmacKey(secret: string, usage: "sign" | "verify"): Promise<CryptoKey> {
  return crypto.subtle.importKey("raw", enc.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, [usage]);
}

/** Token: <b64url payload JSON {sub,iat,exp}>.<b64url HMAC-SHA256> */
export async function signToken(sub: string, ttlSeconds: number, secret: string, now = Date.now()): Promise<string> {
  const iat = Math.floor(now / 1000);
  const body = b64uEncode(enc.encode(JSON.stringify({ sub, iat, exp: iat + ttlSeconds })));
  const sig = new Uint8Array(await crypto.subtle.sign("HMAC", await hmacKey(secret, "sign"), enc.encode(body)));
  return `${body}.${b64uEncode(sig)}`;
}

/** Returns the subject for a valid, unexpired token, otherwise null. */
export async function verifyToken(token: string, secret: string, now = Date.now()): Promise<string | null> {
  const parts = token.split(".");
  if (parts.length !== 2) return null;
  const sig = b64uDecode(parts[1]);
  if (!sig) return null;
  // crypto.subtle.verify compares in constant time.
  const ok = await crypto.subtle.verify("HMAC", await hmacKey(secret, "verify"), sig, enc.encode(parts[0]));
  if (!ok) return null;
  const raw = b64uDecode(parts[0]);
  if (!raw) return null;
  try {
    const p = JSON.parse(new TextDecoder().decode(raw));
    if (typeof p.sub !== "string" || typeof p.exp !== "number" || p.exp <= Math.floor(now / 1000)) return null;
    return p.sub;
  } catch {
    return null;
  }
}
