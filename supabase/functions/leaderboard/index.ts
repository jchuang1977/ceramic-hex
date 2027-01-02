import { validateRequest } from "./validation.ts";

const url = Deno.env.get("SUPABASE_URL")!;
// Managed Edge environments supply this server-only key; never put it in an APK.
const serverKey = Deno.env.get("LEADERBOARD_SECRET_KEY") ?? Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
const publishableKey = Deno.env.get("LEADERBOARD_PUBLISHABLE_KEY") ?? Deno.env.get("SUPABASE_ANON_KEY");

function reply(body: unknown, status = 200): Response {
  return Response.json(body, { status, headers: { "Cache-Control": "no-store" } });
}

Deno.serve(async (req: Request) => {
  if (req.method !== "POST") return reply({ error: "method_not_allowed" }, 405);
  if (!serverKey || !publishableKey) return reply({ error: "backend_unavailable" }, 503);
  const bearer = req.headers.get("Authorization");
  if (!bearer?.startsWith("Bearer ") || bearer.length > 8192) return reply({ error: "unauthorized" }, 401);
  try {
    // Validate signature, expiry and user existence with Auth, never decode and trust a JWT.
    const auth = await fetch(`${url}/auth/v1/user`, {
      headers: { apikey: publishableKey, Authorization: bearer }, signal: AbortSignal.timeout(8000),
    });
    if (!auth.ok) return reply({ error: auth.status >= 500 ? "backend_unavailable" : "unauthorized" }, auth.status >= 500 ? 503 : 401);
    const user = await auth.json();
    // Bound the streamed body too; Content-Length alone can be omitted or forged.
    const reader = req.body?.getReader();
    if (!reader) return reply({ error: "invalid_request" }, 400);
    const chunks: Uint8Array[] = [];
    let bytes = 0;
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      bytes += value.length;
      if (bytes > 4096) { await reader.cancel(); return reply({ error: "payload_too_large" }, 413); }
      chunks.push(value);
    }
    const raw = new Uint8Array(bytes);
    let at = 0;
    for (const chunk of chunks) { raw.set(chunk, at); at += chunk.length; }
    let body;
    try { body = JSON.parse(new TextDecoder().decode(raw)); }
    catch { return reply({ error: "invalid_request" }, 400); }
    const checked = validateRequest(body);
    if (checked.error) return reply({ error: checked.error }, 400);
    const input = checked.value!;
    const result = await fetch(`${url}/rest/v1/rpc/leaderboard_api`, {
      method: "POST",
      headers: {
        apikey: serverKey, "Content-Type": "application/json",
        ...(serverKey.startsWith("sb_secret_") ? {} : { Authorization: `Bearer ${serverKey}` }),
      },
      body: JSON.stringify({ p_user: user.id, p_action: input.action, p_game: input.game_id, p_data: input }),
      signal: AbortSignal.timeout(10000),
    });
    if (!result.ok) return reply({ error: "backend_unavailable" }, 503);
    const data = await result.json();
    const status = !data.error ? 200 : data.error === "rate_limited" ? 429 : data.error === "blocked" ? 403 : 400;
    const response = reply(data, status);
    if (data.retry_after) response.headers.set("Retry-After", String(data.retry_after));
    return response;
  } catch {
    return reply({ error: "backend_unavailable" }, 503);
  }
});
