import { hashPassword, signToken, verifyPassword, verifyToken } from "./crypto";

export interface Env {
  STREAMOLOGY_API_BASE_URL: string;
  STREAMOLOGY_APP_TOKEN: string;
  VIEWER_USERS: string;
  TOKEN_SIGNING_KEY: string;
  TOKEN_TTL_SECONDS?: string;
  ALLOWED_ORIGINS?: string;
}

/**
 * Pluggable verifier (JWT/OIDC later). Return the viewer subject when the request
 * is authenticated, or null. Only this hook is in scope for alternative auth.
 */
export type AuthHook = (request: Request, env: Env) => Promise<string | null>;

const PROBLEM_TITLES: Record<string, [number, string]> = {
  unauthenticated: [401, "Unauthenticated"],
  not_found: [404, "Not Found"],
  method_not_allowed: [405, "Method Not Allowed"],
  rate_limited: [429, "Too Many Requests"],
  service_unavailable: [503, "Service Unavailable"],
};

const SEGMENT = /^[A-Za-z0-9._-]+$/;
const DIGITS = /^[0-9]+$/;
const LOGIN_MAX_FAILURES = 5;
const LOGIN_WINDOW_MS = 60_000;
// Per-isolate failure counters: best-effort rate limiting. Use a Cloudflare WAF
// rate-limiting rule on /auth/login for a global limit.
const failures = new Map<string, { count: number; reset: number }>();

// Only password checks (login and HTTP Basic) are rate limited; Bearer tokens never count.
function rateLimited(client: string): boolean {
  const entry = failures.get(client);
  return !!entry && entry.reset > Date.now() && entry.count >= LOGIN_MAX_FAILURES;
}

function recordFailure(client: string): void {
  const now = Date.now();
  const entry = failures.get(client);
  const cur = entry && entry.reset > now ? entry : { count: 0, reset: now + LOGIN_WINDOW_MS };
  cur.count++;
  failures.set(client, cur);
  if (failures.size > 10000) for (const [k, v] of failures) if (v.reset <= now) failures.delete(k);
}

const clientOf = (request: Request) => request.headers.get("CF-Connecting-IP") ?? "unknown";
const tooManyRequests = () => problem("rate_limited", { "Retry-After": "60" });

function problem(code: string, extra: Record<string, string> = {}): Response {
  const [status, title] = PROBLEM_TITLES[code];
  return new Response(
    JSON.stringify({ type: `https://docs.streamology.live/problems/${code}`, title, status, code }),
    { status, headers: { "Content-Type": "application/problem+json", "Cache-Control": "no-store", ...extra } },
  );
}

const unauthenticated = () => problem("unauthenticated", { "WWW-Authenticate": "Bearer" });

/** Maps a path to the upstream path, or null when it is not on the allow-list. */
function matchRoute(pathname: string): string | null {
  const seg = pathname.split("/");
  if (seg[0] !== "") return null;
  const parts = seg.slice(1);
  const ok = (s: string | undefined) => !!s && SEGMENT.test(s) && s !== "." && s !== "..";
  if (parts.length === 1 && parts[0] === "streams") return "/streams";
  if (parts.length === 1 && parts[0] === "clips") return "/clips";
  if (parts.length === 1 && parts[0] === "player-config") return "/player-config";
  if (parts.length === 2 && parts[0] === "streams" && ok(parts[1])) return `/streams/${parts[1]}`;
  if (parts.length === 3 && parts[0] === "streams" && ok(parts[1]) && parts[2] === "status") {
    return `/streams/${parts[1]}/status`;
  }
  if (parts.length === 2 && parts[0] === "clips" && DIGITS.test(parts[1])) return `/clips/${parts[1]}`;
  if (parts.length === 3 && parts[0] === "clips" && DIGITS.test(parts[1]) && parts[2] === "media") {
    return `/clips/${parts[1]}/media`;
  }
  return null;
}

interface ViewerUser {
  username: string;
  password_hash: string;
}

function parseUsers(env: Env): ViewerUser[] {
  try {
    const v = JSON.parse(env.VIEWER_USERS ?? "[]");
    return Array.isArray(v) ? v.filter((u) => typeof u?.username === "string" && typeof u?.password_hash === "string") : [];
  } catch {
    return [];
  }
}

// Hash verified when the user is unknown so timing does not reveal valid usernames.
let dummyHash: Promise<string> | undefined;

async function checkCredentials(env: Env, username: string, password: string): Promise<boolean> {
  const user = parseUsers(env).find((u) => u.username === username);
  if (!user) {
    await verifyPassword(password, await (dummyHash ??= hashPassword("dummy")));
    return false;
  }
  return verifyPassword(password, user.password_hash);
}

/** Default verifier: Bearer viewer token, falling back to HTTP Basic. */
export const defaultAuthHook: AuthHook = async (request, env) => {
  const header = request.headers.get("Authorization") ?? "";
  const space = header.indexOf(" ");
  const scheme = space < 0 ? "" : header.slice(0, space).toLowerCase();
  const value = space < 0 ? "" : header.slice(space + 1).trim();
  if (scheme === "bearer") {
    return env.TOKEN_SIGNING_KEY ? verifyToken(value, env.TOKEN_SIGNING_KEY) : null;
  }
  if (scheme === "basic") {
    let decoded: string;
    try {
      decoded = new TextDecoder().decode(Uint8Array.from(atob(value), (c) => c.charCodeAt(0)));
    } catch {
      return null;
    }
    const i = decoded.indexOf(":");
    if (i < 0) return null;
    const username = decoded.slice(0, i);
    return (await checkCredentials(env, username, decoded.slice(i + 1))) ? username : null;
  }
  return null;
};

async function login(request: Request, env: Env): Promise<Response> {
  const client = clientOf(request);
  if (rateLimited(client)) return tooManyRequests();

  let body: { username?: unknown; password?: unknown } = {};
  try {
    body = await request.json();
  } catch {
    // Malformed JSON is treated as failed credentials.
  }
  const ok =
    typeof body?.username === "string" &&
    typeof body?.password === "string" &&
    !!env.TOKEN_SIGNING_KEY &&
    (await checkCredentials(env, body.username, body.password));
  if (!ok) {
    recordFailure(client);
    return unauthenticated();
  }
  const ttl = Number(env.TOKEN_TTL_SECONDS) > 0 ? Number(env.TOKEN_TTL_SECONDS) : 3600;
  const token = await signToken(body.username as string, ttl, env.TOKEN_SIGNING_KEY);
  return new Response(JSON.stringify({ token, token_type: "Bearer", expires_in: ttl }), {
    status: 200,
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
  });
}

async function forward(request: Request, env: Env, upstreamPath: string, search: string): Promise<Response> {
  let base: URL;
  try {
    base = new URL(env.STREAMOLOGY_API_BASE_URL);
  } catch {
    return problem("service_unavailable");
  }
  if (base.protocol !== "https:" || !env.STREAMOLOGY_APP_TOKEN) return problem("service_unavailable");

  const headers = new Headers({ Accept: "application/json", Authorization: `Bearer ${env.STREAMOLOGY_APP_TOKEN}` });
  const inm = request.headers.get("If-None-Match");
  if (inm) headers.set("If-None-Match", inm);

  let upstream: Response;
  try {
    upstream = await fetch(`${base.origin}/api/v2${upstreamPath}${search}`, { method: "GET", headers, redirect: "manual" });
  } catch {
    return problem("service_unavailable");
  }
  // Redirects are never followed or relayed (a Location could point anywhere); 304 is not a redirect.
  const st = upstream.status;
  if ([502, 503, 504].includes(st) || (st >= 300 && st < 400 && st !== 304)) return problem("service_unavailable");

  const out = new Headers({ "X-Content-Type-Options": "nosniff" });
  for (const h of ["Content-Type", "ETag"]) {
    const v = upstream.headers.get(h);
    if (v) out.set(h, v);
  }
  // Responses are per-viewer: never shared-cacheable. include=media or an upstream
  // no-store directive (exact match) yields no-store; "public" is stripped and "private" ensured.
  const wantsMedia = new URL(request.url).searchParams.getAll("include").some((v) => v.split(",").some((p) => p.trim() === "media"));
  const directives = (upstream.headers.get("Cache-Control") ?? "").split(",").map((d) => d.trim()).filter(Boolean);
  const name = (d: string) => d.split("=")[0].toLowerCase();
  let cc: string;
  if (wantsMedia || directives.some((d) => name(d) === "no-store")) {
    cc = "no-store";
  } else {
    const kept = directives.filter((d) => name(d) !== "public");
    cc = (kept.some((d) => name(d) === "private") ? kept : ["private", ...kept]).join(", ");
  }
  out.set("Cache-Control", cc);
  return new Response(upstream.status === 304 ? null : upstream.body, { status: upstream.status, headers: out });
}

// "*" answers with a literal "*"; otherwise the matching origin is echoed with Vary: Origin.
function corsOrigin(request: Request, env: Env): { value: string; vary: boolean } | null {
  const origin = request.headers.get("Origin");
  const allowed = (env.ALLOWED_ORIGINS ?? "").split(",").map((s) => s.trim()).filter(Boolean);
  if (!origin) return null;
  if (allowed.includes("*")) return { value: "*", vary: false };
  return allowed.includes(origin) ? { value: origin, vary: true } : null;
}

function withCors(request: Request, env: Env, res: Response): Response {
  const cors = corsOrigin(request, env);
  if (!cors) return res;
  const out = new Response(res.body, res);
  out.headers.set("Access-Control-Allow-Origin", cors.value);
  if (cors.vary) out.headers.append("Vary", "Origin");
  out.headers.set("Access-Control-Expose-Headers", "ETag");
  return out;
}

async function route(request: Request, env: Env, authHook: AuthHook): Promise<Response> {
  const url = new URL(request.url);
  if (request.method === "OPTIONS" && corsOrigin(request, env)) {
    return new Response(null, {
      status: 204,
      headers: {
        "Access-Control-Allow-Methods": "GET, POST",
        "Access-Control-Allow-Headers": "Authorization, Content-Type, If-None-Match",
        "Access-Control-Max-Age": "600",
      },
    });
  }

  if (url.pathname === "/healthz") {
    if (request.method !== "GET" && request.method !== "HEAD") return problem("method_not_allowed", { Allow: "GET, HEAD" });
    return new Response(request.method === "HEAD" ? null : "ok\n", { headers: { "Content-Type": "text/plain; charset=utf-8" } });
  }

  if (url.pathname === "/auth/login") {
    return request.method === "POST" ? login(request, env) : problem("method_not_allowed", { Allow: "POST" });
  }

  // Authenticate before any routing or upstream call.
  // A Basic attempt is refused up front while the client is blocked; its failures are counted.
  const basic = /^basic\s/i.test(request.headers.get("Authorization") ?? "");
  const client = clientOf(request);
  if (basic && rateLimited(client)) return tooManyRequests();
  if (!(await authHook(request, env))) {
    if (basic) recordFailure(client);
    return unauthenticated();
  }

  const upstreamPath = matchRoute(url.pathname);
  if (!upstreamPath) return problem("not_found");
  if (request.method !== "GET") return problem("method_not_allowed", { Allow: "GET" });
  return forward(request, env, upstreamPath, url.search);
}

export function createHandler(authHook: AuthHook = defaultAuthHook) {
  return {
    async fetch(request: Request, env: Env): Promise<Response> {
      let res: Response;
      try {
        res = await route(request, env, authHook);
      } catch {
        res = problem("service_unavailable");
      }
      // Log method, path and status only: never headers, query, bodies or secrets.
      console.log(JSON.stringify({ method: request.method, path: new URL(request.url).pathname, status: res.status }));
      const safe = new Response(res.body, res);
      safe.headers.set("X-Content-Type-Options", "nosniff");
      return withCors(request, env, safe);
    },
  };
}

export default createHandler();
