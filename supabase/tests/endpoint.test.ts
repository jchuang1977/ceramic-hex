import assert from "node:assert/strict";
import test from "node:test";

let handler: (req: Request) => Promise<Response>;
(globalThis as any).Deno = {
  env: { get: (key: string) => ({ SUPABASE_URL: "https://example.invalid",
    LEADERBOARD_SECRET_KEY: "sb_secret_test", LEADERBOARD_PUBLISHABLE_KEY: "sb_publishable_test" }[key]) },
  serve: (value: typeof handler) => { handler = value; },
};
await import("../functions/leaderboard/index.ts");

const request = (body: object, auth = true) => new Request("https://example.invalid/functions/v1/leaderboard", {
  method: "POST", headers: { "Content-Type": "application/json", ...(auth ? { Authorization: "Bearer visitor" } : {}) },
  body: JSON.stringify(body),
});
test("endpoint requires verified Auth and ignores a forged body user ID", async () => {
  let rpcCalls = 0;
  const original = globalThis.fetch;
  try {
    globalThis.fetch = async (url: any, options: any) => {
      if (String(url).endsWith("/auth/v1/user")) return Response.json({ id: "verified-user" });
      rpcCalls++;
      const body = JSON.parse(options.body);
      assert.equal(body.p_user, "verified-user");
      assert.equal(options.headers.apikey, "sb_secret_test");
      assert.equal(options.headers.Authorization, undefined);
      return Response.json({ display_name: "玩家" });
    };
    assert.equal((await handler(request({ action: "player", game_id: "ceramic_hex" }, false))).status, 401);
    assert.equal(rpcCalls, 0);
    const response = await handler(request({ action: "player", game_id: "ceramic_hex", user_id: "forged" }));
    assert.equal(response.status, 200);
    assert.equal(rpcCalls, 1);
    globalThis.fetch = async () => Response.json({ error: "bad_token" }, { status: 401 });
    assert.equal((await handler(request({ action: "player", game_id: "ceramic_hex" }))).status, 401);
  } finally { globalThis.fetch = original; }
});
test("endpoint bounds streamed payload and rejects invalid names before RPC", async () => {
  const original = globalThis.fetch;
  try {
    globalThis.fetch = async (url: any) => {
      assert.ok(String(url).endsWith("/auth/v1/user"));
      return Response.json({ id: "verified-user" });
    };
    assert.equal((await handler(request({ action: "rename", game_id: "ceramic_hex", display_name: "x" }))).status, 400);
    assert.equal((await handler(request({ action: "player", game_id: "ceramic_hex", extra: "x".repeat(5000) }))).status, 413);
  } finally { globalThis.fetch = original; }
});
