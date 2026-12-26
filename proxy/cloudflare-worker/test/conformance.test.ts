// Integration tests: run the shared proxy/conformance cases against the Worker with
// a stub Streamology API that serves fixtures/mock-proxy/. Extend this file for custom auth hooks.
import { afterEach, beforeAll, describe, expect, it, vi } from "vitest";
import cases from "../../conformance/cases.json";
import worker, { createHandler, type Env } from "../src/index";
import { hashPassword, signToken, verifyPassword } from "../src/crypto";
import vectors from "../../conformance/password-vectors.json";

const fixtures = import.meta.glob("../../../fixtures/mock-proxy/*.json", { eager: true, import: "default" }) as Record<string, unknown>;
const fixture = (name: string) => fixtures[`../../../fixtures/mock-proxy/${name}`];

const APP_TOKEN = cases.config.app_token;
const PASSWORD = "TEST-PASSWORD";
const SIGNING_KEY = "TEST-SIGNING-KEY";

interface Captured { url: URL; headers: Headers }
let captured: Captured[] = [];
let logs: string[] = [];
let env: Env;
let ipCounter = 0;

function defaultFixture(url: URL): string {
  const p = url.pathname.replace("/api/v2", "");
  if (p === "/streams") return "streams-list.json";
  if (p === "/streams/status") return "streams-status.json";
  if (p.endsWith("/status")) return "stream-status.json";
  if (p === "/player-config") return "player-config.json";
  if (p.startsWith("/streams/")) return "stream-detail.json";
  if (p.endsWith("/media")) return "clip-media.json";
  if (p.startsWith("/clips/")) return "clip-detail.json";
  return url.searchParams.get("tag") === "news" ? "clips-list-tag-news.json" : "clips-list.json";
}

function stubUpstream(stub?: { status?: number; body_fixture?: string; network?: boolean; headers?: Record<string, string> }) {
  vi.stubGlobal("fetch", async (input: string | URL | Request, init?: RequestInit) => {
    const url = new URL(typeof input === "string" || input instanceof URL ? input : input.url);
    captured.push({ url, headers: new Headers(init?.headers) });
    if (stub?.network) throw new TypeError("network down");
    const status = stub?.status ?? 200;
    const body = JSON.stringify(fixture(stub?.body_fixture ?? defaultFixture(url)));
    return new Response(body, { status, headers: { "Content-Type": status >= 400 ? "application/problem+json" : "application/json", ETag: '"v1"', "Set-Cookie": "x=1", ...stub?.headers } });
  });
}

beforeAll(async () => {
  env = {
    STREAMOLOGY_API_BASE_URL: "https://api.test",
    STREAMOLOGY_APP_TOKEN: APP_TOKEN,
    VIEWER_USERS: JSON.stringify([{ username: cases.config.viewer, password_hash: await hashPassword(PASSWORD) }]),
    TOKEN_SIGNING_KEY: SIGNING_KEY,
    TOKEN_TTL_SECONDS: "3600",
  };
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
  captured = [];
  logs = [];
});

async function call(method: string, path: string, init: { headers?: Record<string, string>; json?: unknown } = {}, e: Env = env, handler = worker) {
  vi.spyOn(console, "log").mockImplementation((...a) => { logs.push(a.join(" ")); });
  const headers = new Headers({ "CF-Connecting-IP": `10.0.0.${++ipCounter}`, ...init.headers });
  const body = init.json === undefined ? undefined : JSON.stringify(init.json);
  if (body) headers.set("Content-Type", "application/json");
  return handler.fetch(new Request(`https://proxy.test${path}`, { method, headers, body }), e);
}

const credential = async (kind?: string): Promise<Record<string, string>> => {
  switch (kind) {
    case "bearer": return bearer();
    case "expired": return { Authorization: `Bearer ${await signToken(cases.config.viewer, 60, SIGNING_KEY, Date.now() - 7_200_000)}` };
    case "bearer-forged": return { Authorization: `Bearer ${await signToken(cases.config.viewer, 3600, "another-key")}` };
    case "basic": return { Authorization: `Basic ${btoa(`${cases.config.viewer}:${PASSWORD}`)}` };
    case "basic-bad": return { Authorization: `Basic ${btoa(`${cases.config.viewer}:wrong`)}` };
    default: return {};
  }
};

async function bearer() {
  return { Authorization: `Bearer ${await signToken(cases.config.viewer, 3600, SIGNING_KEY)}` };
}

describe("shared conformance cases", () => {
  for (const c of cases.cases as any[]) {
    it(c.id, async () => {
      stubUpstream(c.stub ? { ...c.stub } : undefined);
      // One client IP per case so setup requests and the main request share a rate-limit bucket.
      const ip = `198.51.100.${++ipCounter}`;
      const e: Env = { ...env, ...(c.env ?? {}) };
      for (const b of c.before ?? []) {
        for (let i = 0; i < b.times; i++) {
          await (await call(b.request.method, b.request.path, { headers: { "CF-Connecting-IP": ip, ...(await credential(b.auth)), ...(b.request.headers ?? {}) }, json: b.request.json }, e)).text();
        }
      }
      captured = [];
      const headers = { "CF-Connecting-IP": ip, ...(await credential(c.auth)), ...(c.request.headers ?? {}) };
      const res = await call(c.request.method, c.request.path, { headers, json: c.request.json }, e);
      const text = await res.text();

      expect(res.status).toBe(c.expect.status);
      for (const [k, v] of Object.entries(c.expect.headers ?? {})) expect(res.headers.get(k)).toBe(v);
      for (const k of c.expect.headers_absent ?? []) expect(res.headers.get(k)).toBeNull();
      if (c.expect.problem_title) expect(JSON.parse(text).title).toBe(c.expect.problem_title);
      if (c.expect.problem_code) {
        expect(res.headers.get("Content-Type")).toContain("application/problem+json");
        expect(JSON.parse(text).code).toBe(c.expect.problem_code);
      }
      if (c.expect.body_fixture) {
        const want = fixture(c.expect.body_fixture) as Record<string, unknown>;
        const got = JSON.parse(text);
        if (c.expect.match === "keys") expect(Object.keys(got).sort()).toEqual(Object.keys(want).sort());
        else expect(got).toEqual(want);
      }

      if (c.upstream === "none") {
        expect(captured).toHaveLength(0);
      } else {
        expect(captured).toHaveLength(1);
        const u = captured[0];
        expect(u.url.origin).toBe("https://api.test");
        expect(u.url.pathname).toBe(c.upstream.path);
        expect(u.url.search.replace(/^\?/, "")).toBe(c.upstream.query ?? "");
        if (c.upstream.attaches_app_token) expect(u.headers.get("Authorization")).toBe(`Bearer ${APP_TOKEN}`);
        for (const h of c.upstream.drops_headers ?? []) expect(u.headers.has(h)).toBe(false);
      }
      for (const s of c.expect.absent_everywhere ?? []) {
        expect(text).not.toContain(s);
        expect([...res.headers.values()].join("\n")).not.toContain(s);
        expect(logs.join("\n")).not.toContain(s);
      }
      expect(logs.join("\n")).not.toContain(APP_TOKEN);
      expect(logs.join("\n")).not.toContain(PASSWORD);
    });
  }
});

describe("additional contract checks", () => {
  it("accepts basic auth fallback", async () => {
    stubUpstream();
    const res = await call("GET", "/streams", { headers: { Authorization: `Basic ${btoa(`viewer:${PASSWORD}`)}` } });
    expect(res.status).toBe(200);
  });

  it("rejects bad basic auth, expired and tampered tokens without upstream calls", async () => {
    stubUpstream();
    const expired = await signToken("viewer", 60, SIGNING_KEY, Date.now() - 120_000);
    const good = await signToken("viewer", 60, SIGNING_KEY);
    for (const auth of [`Basic ${btoa("viewer:nope")}`, `Bearer ${expired}`, `Bearer ${good}x`, `Bearer ${await signToken("viewer", 60, "other-key")}`]) {
      const res = await call("GET", "/clips", { headers: { Authorization: auth } });
      expect(res.status).toBe(401);
    }
    expect(captured).toHaveLength(0);
  });

  it("returns 405 with Allow: GET for write methods on every route", async () => {
    stubUpstream();
    for (const path of ["/streams", "/streams/demo", "/clips", "/clips/1", "/clips/1/media", "/streams/status", "/streams/demo/status", "/player-config"]) {
      for (const m of ["POST", "PUT", "PATCH", "DELETE"]) {
        const res = await call(m, path, { headers: await bearer() });
        expect(res.status).toBe(405);
        expect(res.headers.get("Allow")).toBe("GET");
      }
    }
    expect(captured).toHaveLength(0);
  });

  it("rejects traversal, encoded slashes and non-digit clip ids", async () => {
    stubUpstream();
    for (const path of ["/clips/abc", "/streams/a%2Fb", "/streams/%2e%2e%2fclips", "/clips/1/extra", "/api/v2/clips", "/streams/a/status/x", "/streams/a%2Fb/status", "/player-config/x"]) {
      const res = await call("GET", path, { headers: await bearer() });
      expect(res.status).toBe(404);
    }
    expect(captured).toHaveLength(0);
  });

  it("passes ETag and 304 through, strips Set-Cookie, marks responses private", async () => {
    stubUpstream();
    const ok = await call("GET", "/streams", { headers: await bearer() });
    expect(ok.headers.get("ETag")).toBe('"v1"');
    expect(ok.headers.get("Set-Cookie")).toBeNull();
    expect(ok.headers.get("Cache-Control")).toBe("private");
    expect(ok.headers.get("X-Content-Type-Options")).toBe("nosniff");

    vi.stubGlobal("fetch", async () => new Response(null, { status: 304, headers: { ETag: '"v1"' } }));
    const nm = await call("GET", "/streams", { headers: { ...(await bearer()), "If-None-Match": '"v1"' } });
    expect(nm.status).toBe(304);
  });

  it("never caches include=media", async () => {
    stubUpstream();
    const res = await call("GET", "/clips?include=media", { headers: await bearer() });
    expect(res.headers.get("Cache-Control")).toBe("no-store");
  });

  it("maps network failure to 503 service_unavailable", async () => {
    stubUpstream({ network: true });
    const res = await call("GET", "/streams", { headers: await bearer() });
    expect(res.status).toBe(503);
    expect((await res.json() as any).code).toBe("service_unavailable");
  });

  it("rejects a non-HTTPS STREAMOLOGY_API_BASE_URL before any upstream call", async () => {
    stubUpstream();
    const res = await call("GET", "/streams", { headers: await bearer() }, { ...env, STREAMOLOGY_API_BASE_URL: "http://api.test" });
    expect(res.status).toBe(503);
    expect(captured).toHaveLength(0);
  });

  it("rate-limits repeated failed logins per client", async () => {
    stubUpstream();
    const headers = { "CF-Connecting-IP": "203.0.113.9" };
    const codes: number[] = [];
    for (let i = 0; i < 7; i++) codes.push((await call("POST", "/auth/login", { headers, json: { username: "viewer", password: "bad" } })).status);
    expect(codes.slice(0, 5)).toEqual([401, 401, 401, 401, 401]);
    expect(codes.slice(5)).toEqual([429, 429]);
  });

  it("issues tokens that authenticate subsequent requests", async () => {
    stubUpstream();
    const login = await call("POST", "/auth/login", { json: { username: "viewer", password: PASSWORD } });
    const { token } = (await login.json()) as { token: string };
    const res = await call("GET", "/streams", { headers: { Authorization: `Bearer ${token}` } });
    expect(res.status).toBe(200);
  });

  it("supports a replacement auth hook", async () => {
    stubUpstream();
    const handler = createHandler(async (req) => (req.headers.get("X-Test-User") ? "hook-user" : null));
    expect((await call("GET", "/streams", {}, env, handler)).status).toBe(401);
    expect((await call("GET", "/streams", { headers: { "X-Test-User": "a" } }, env, handler)).status).toBe(200);
  });

  it("applies CORS only for allowed origins", async () => {
    stubUpstream();
    const e = { ...env, ALLOWED_ORIGINS: "https://app.example" };
    const pre = await call("OPTIONS", "/streams", { headers: { Origin: "https://app.example" } }, e);
    expect(pre.status).toBe(204);
    expect(pre.headers.get("Access-Control-Allow-Origin")).toBe("https://app.example");
    const other = await call("GET", "/streams", { headers: { ...(await bearer()), Origin: "https://evil.example" } }, e);
    expect(other.headers.get("Access-Control-Allow-Origin")).toBeNull();
  });
});

describe("password hash vectors", () => {
  it("verifies shared vectors identically to the Go proxy", async () => {
    for (const v of vectors.vectors) {
      expect(await verifyPassword(v.password, v.hash), v.id).toBe(v.valid);
    }
  });

  it("generates hashes in the shared format", async () => {
    const h = await hashPassword(PASSWORD);
    const [scheme, iter, salt, key] = h.split("$");
    expect([scheme, iter]).toEqual(["pbkdf2-sha256", "100000"]);
    expect(`${salt}${key}`).toMatch(/^[A-Za-z0-9_-]+$/);
  });
});
