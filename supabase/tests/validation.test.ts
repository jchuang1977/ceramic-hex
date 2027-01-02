import assert from "node:assert/strict";
import test from "node:test";
import { validateName, validateRequest } from "../functions/leaderboard/validation.ts";

test("names count graphemes, allow duplicate names and reject control characters", () => {
  assert.equal(validateName("  陶磚玩家  "), "陶磚玩家");
  assert.equal(validateName("👨‍👩‍👧‍👦玩家"), "👨‍👩‍👧‍👦玩家");
  assert.equal(validateName("a\u0301b"), "a\u0301b");
  for (const name of ["a", " ", "abc\n", "ab\ncd", "x".repeat(13)]) {
    assert.equal(validateName(name), null);
  }
});
test("requests reject unsafe scores and unknown operations", () => {
  for (const score of [-10, 1.5, "100", Number.MAX_SAFE_INTEGER + 1]) {
    assert.equal(validateRequest({ action: "submit", game_id: "ceramic_hex", score }).error, "invalid_score");
  }
  assert.equal(validateRequest({ action: "admin", game_id: "ceramic_hex" }).error, "invalid_request");
  assert.equal(validateRequest({ action: "board", game_id: "../game" }).error, "invalid_request");
  assert.equal(validateRequest({ action: "rename", game_id: "ceramic_hex", display_name: "玩家" }).value?.display_name, "玩家");
});
