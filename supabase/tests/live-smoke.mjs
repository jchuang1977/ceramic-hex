// Explicitly invoked only after creating a disposable game; never run by npm test.
import assert from 'node:assert/strict';
import { writeFile, mkdir } from 'node:fs/promises';
import { dirname } from 'node:path';

const base = process.env.SUPABASE_URL;
const key = process.env.SUPABASE_PUBLISHABLE_KEY;
const game = process.env.TEST_GAME_ID;
const reportPath = process.env.TEST_REPORT_PATH;
if (!base?.startsWith('https://') || !key?.startsWith('sb_publishable_') ||
    !game?.startsWith('ceramic_hex_acceptance_') || !reportPath) throw Error('Explicit test configuration is required');
const visitors = [];
const checks = [];
const marker = crypto.randomUUID();
const report = { game, marker, users: [], checks, cleanup: [], complete: false };
async function save() { await mkdir(dirname(reportPath), { recursive: true }); await writeFile(reportPath, JSON.stringify(report, null, 2)); }
async function http(path, body, token) {
  const response = await fetch(base + path, { method: 'POST', headers: {
    apikey: key, 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}),
  }, body: JSON.stringify(body), signal: AbortSignal.timeout(25000) });
  const raw = await response.text();
  return { status: response.status, body: raw ? JSON.parse(raw) : {} };
}
async function call(visitor, action, data = {}) {
  return http('/functions/v1/leaderboard', { action, game_id: game, ...data }, visitor?.access_token);
}
function matchId() {
  const stamp = Date.now().toString(16).padStart(12, '0');
  return `${stamp.slice(0, 8)}-${stamp.slice(8)}-7abc-8abc-${crypto.randomUUID().replaceAll('-', '').slice(0, 12)}`;
}
const submission = (score, id = matchId(), mode = 'classic') => ({ mode_id: mode, rules_version: 1, score, match_id: id });
const board = (mode = 'classic', period = 'all_time') => ({ mode_id: mode, rules_version: 1, period });
try {
  const invalid = await call(null, 'player');
  assert.equal(invalid.status, 401);
  checks.push('unauthenticated endpoint rejected');
  for (let i = 0; i < 2; i++) {
    const created = await http('/auth/v1/signup', { data: { leaderboard_acceptance_marker: marker } });
    assert.equal(created.status, 200, `Anonymous signup failed: ${created.body.error_code ?? created.body.error ?? created.status}`);
    assert.ok(created.body.user?.id && created.body.access_token);
    visitors.push(created.body);
    report.users.push(created.body.user.id);
    await save();
  }
  checks.push('two real anonymous Auth sessions');
  const [a, b] = visitors;
  assert.equal((await call(a, 'player')).status, 200);
  const id = matchId();
  assert.equal((await call(a, 'submit', submission(100, id))).body.accepted, true);
  assert.equal((await call(a, 'submit', submission(100, id))).body.duplicate, true);
  assert.equal((await call(a, 'submit', submission(200, id))).body.error, 'match_conflict');
  assert.equal((await call(a, 'submit', submission(90))).body.accepted, true);
  assert.equal((await call(a, 'submit', submission(200, matchId(), 'sprint'))).body.accepted, true);
  assert.equal((await call(b, 'submit', submission(100))).body.accepted, true);
  checks.push('submit, idempotency, conflict and lower score protection');
  const all = (await call(a, 'board', board())).body;
  assert.equal(all.me.score, 100);
  assert.deepEqual(all.entries.map(row => row.rank), [1, 1]);
  assert.ok(all.entries.every(row => !Object.hasOwn(row, 'user_id')));
  assert.equal((await call(a, 'board', board('sprint'))).body.me.score, 200);
  assert.equal((await call(a, 'board', board('classic', 'weekly'))).body.me.score, 100);
  checks.push('shared ties, weekly ranking, mode separation and public-only fields');
  assert.equal((await call(a, 'rename', { display_name: '驗收陶磚' })).status, 200);
  assert.equal((await call(a, 'rename', { display_name: '第二名稱' })).body.error, 'name_cooldown');
  assert.equal((await call(b, 'board', board())).body.entries.some(row => row.display_name === '驗收陶磚'), true);
  checks.push('rename visible to another visitor and server cooldown');
  const direct = await http('/rest/v1/rpc/leaderboard_api', {
    p_user: a.user.id, p_action: 'player', p_game: game, p_data: {},
  }, a.access_token);
  assert.ok([401, 403, 404].includes(direct.status));
  checks.push('direct privileged RPC denied for a real visitor JWT');
  report.complete = true;
} finally {
  for (const visitor of visitors) {
    try {
      const deleted = await call(visitor, 'delete');
      const logout = await http('/auth/v1/logout', {}, visitor.access_token);
      report.cleanup.push({ user: visitor.user.id, game_data_deleted: deleted.body.deleted === true,
        session_revoked: logout.status === 204 || logout.status === 200 });
    } catch { report.cleanup.push({ user: visitor.user.id, needs_cleanup: true }); }
  }
  await save();
  console.log(JSON.stringify({ complete: report.complete, checks, report: reportPath, cleanup: report.cleanup }, null, 2));
}
