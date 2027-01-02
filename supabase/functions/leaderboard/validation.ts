export const allowedActions = new Set(["player", "rename", "submit", "board", "delete"]);

export function validateName(value: unknown): string | null {
  if (typeof value !== "string") return null;
  if (/[\p{Cc}\p{Zl}\p{Zp}]/u.test(value)) return null;
  const name = value.trim();
  if (/[\p{Cc}\p{Zl}\p{Zp}]/u.test(name) || name.length > 128) return null;
  const count = [...new Intl.Segmenter("und", { granularity: "grapheme" }).segment(name)].length;
  return count >= 2 && count <= 12 ? name : null;
}

export function validateRequest(body: unknown): { error?: string; value?: Record<string, unknown> } {
  if (!body || typeof body !== "object" || Array.isArray(body)) return { error: "invalid_request" };
  const input = body as Record<string, unknown>;
  if (!allowedActions.has(String(input.action)) || typeof input.game_id !== "string" ||
      !/^[a-z0-9_]{1,64}$/.test(input.game_id)) return { error: "invalid_request" };
  if (input.action === "rename") {
    const name = validateName(input.display_name);
    if (name === null) return { error: "invalid_name" };
    return { value: { ...input, display_name: name } };
  }
  if (input.action === "submit" && (!Number.isSafeInteger(input.score) || Number(input.score) < 0)) {
    return { error: "invalid_score" };
  }
  return { value: input };
}
