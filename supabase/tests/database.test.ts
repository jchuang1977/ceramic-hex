import assert from "node:assert/strict";
import test from "node:test";
import { readFile } from "node:fs/promises";
import { PGlite } from "@electric-sql/pglite";

const migration = await readFile(new URL("../migrations/20270102152058_leaderboard_initial.sql", import.meta.url), "utf8");
const uid = "11111111-1111-4111-8111-111111111111";
const other = "22222222-2222-4222-8222-222222222222";
function matchId(offset = 0) {
  const time = (Date.now() + offset).toString(16).padStart(12, "0");
  return `${time.slice(0, 8)}-${time.slice(8)}-7abc-8abc-${crypto.randomUUID().replaceAll("-", "").slice(0, 12)}`;
}
async function database() {
  const db = new PGlite();
  await db.exec(`create role anon; create role authenticated; create role service_role;
    create schema auth; create table auth.users(id uuid primary key);
    insert into auth.users values ('${uid}'),('${other}');`);
  await db.exec(migration);
  return db;
}
async function api(db: PGlite, action: string, data: object = {}, user = uid, game = "ceramic_hex") {
  const r = await db.query<{ result: any }>(
    "select public.leaderboard_api($1::uuid,$2,$3,$4::jsonb) as result", [user, action, game, JSON.stringify(data)]);
  return r.rows[0].result;
}
const score = (value: number, id = matchId(), mode = "classic") =>
  ({ mode_id: mode, rules_version: 1, score: value, match_id: id });
const board = (mode = "classic", period = "all_time") => ({ mode_id: mode, rules_version: 1, period });

test("migration, idempotency, best score, shared ties and mode isolation", async () => {
  const db = await database();
  try {
    const id = matchId();
    assert.equal((await api(db, "submit", score(100, id))).accepted, true);
    assert.equal((await api(db, "submit", score(100, id))).duplicate, true);
    assert.equal((await api(db, "submit", score(200, id))).error, "match_conflict");
    await api(db, "submit", score(50));
    await api(db, "submit", score(100), other);
    const ranking = await api(db, "board", board());
    assert.equal(ranking.entries.length, 2);
    assert.deepEqual(ranking.entries.map((r: any) => r.rank), [1, 1]);
    assert.equal(ranking.me.score, 100);
    assert.equal((await api(db, "board", board("sprint"))).entries.length, 0);
    assert.equal((await api(db, "board", board("classic", "weekly"))).me.score, 100);
    assert.equal((await api(db, "submit", score(101))).error, "invalid_score");
    assert.equal((await api(db, "submit", score(100, matchId(-8 * 86400000)))).error, "match_expired");
    const counts = await db.query<{ n: number }>("select count(*)::int as n from leaderboard_private.submissions");
    assert.equal(counts.rows[0].n, 3);
  } finally { await db.close(); }
});

test("RLS, grants and RPC cannot be bypassed by an authenticated client", async () => {
  const db = await database();
  try {
    await db.exec("set role authenticated");
    await assert.rejects(api(db, "player"), /permission denied/);
    await assert.rejects(db.query("select * from leaderboard_private.players"), /permission denied/);
    await assert.rejects(db.exec("select public.leaderboard_cleanup()"), /permission denied/);
    await db.exec("reset role");
  } finally { await db.close(); }
});

test("rename cooldown, banned player visibility and per-game deletion", async () => {
  const db = await database();
  try {
    await api(db, "submit", score(100));
    const player = await api(db, "rename", { display_name: "陶磚玩家" });
    assert.equal(player.display_name, "陶磚玩家");
    assert.equal((await api(db, "rename", { display_name: "另一名稱" })).error, "name_cooldown");
    assert.equal((await api(db, "board", board())).entries[0].display_name, "陶磚玩家");
    await db.exec("insert into leaderboard_private.games values ('another',true)");
    await api(db, "player", {}, uid, "another");
    await api(db, "delete");
    const rows = await db.query<{ game_id: string }>("select game_id from leaderboard_private.players");
    assert.deepEqual(rows.rows.map(r => r.game_id), ["another"]);
    await api(db, "submit", score(100));
    await db.query("update leaderboard_private.players set banned=true where game_id='ceramic_hex' and user_id=$1", [uid]);
    assert.equal((await api(db, "board", board(), other)).entries.length, 0);
    assert.equal((await api(db, "player")).error, "blocked");
  } finally { await db.close(); }
});

test("persistent limits and cleanup preserve all-time records", async () => {
  const db = await database();
  try {
    for (let i = 0; i < 6; i++) assert.equal((await api(db, "submit", score(i * 10))).accepted, true);
    assert.equal((await api(db, "submit", score(100))).error, "rate_limited");
    await db.exec("update leaderboard_private.submissions set received_at=now()-interval '31 days'");
    await db.exec("select public.leaderboard_cleanup()");
    assert.equal((await db.query("select * from leaderboard_private.submissions")).rows.length, 0);
    assert.equal((await db.query("select * from leaderboard_private.best_scores where period_id='all_time'")).rows.length, 1);
  } finally { await db.close(); }
});

test("top 50 preserves competition rank 1,2,2,4 and own rank outside the page", async () => {
  const db = await database();
  try {
    const ids = Array.from({ length: 53 }, () => crypto.randomUUID());
    for (let i = 0; i < ids.length; i++) {
      const points = i === 0 ? 1000 : i <= 2 ? 900 : 800 - i * 10;
      await db.query("insert into auth.users values ($1)", [ids[i]]);
      await db.query("insert into leaderboard_private.players(game_id,user_id,display_name) values ('ceramic_hex',$1,'測試玩家')", [ids[i]]);
      await db.query(`insert into leaderboard_private.best_scores values
        ('ceramic_hex','classic',1,'all_time',$1,$2,now())`, [ids[i], points]);
    }
    await api(db, "submit", score(0));
    const ranking = await api(db, "board", board());
    assert.equal(ranking.entries.length, 50);
    assert.deepEqual(ranking.entries.slice(0, 4).map((r: any) => r.rank), [1, 2, 2, 4]);
    assert.equal(ranking.me.rank, 54);
    assert.ok(ranking.entries.every((r: any) => !Object.hasOwn(r, "user_id")));
    await db.exec("insert into leaderboard_private.games values ('other_game',true)");
    await db.exec("insert into leaderboard_private.boards values ('other_game','classic',1,1000000,true)");
    const otherBoard = await api(db, "board", board(), uid, "other_game");
    assert.equal(otherBoard.entries.length, 0);
    assert.equal(otherBoard.me, null);
  } finally { await db.close(); }
});
