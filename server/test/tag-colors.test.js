import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { buildServer } from '../src/index.js';
import { openDb } from '../src/db.js';
import { normalizeColor, tagColorFieldErrors } from '../src/tagcolors.js';

async function mk(extra = {}) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'yadkar-tag-'));
  const db = openDb(path.join(dir, 't.db'));
  const { app } = buildServer({ db, logger: false, rateMax: 1000, ...extra });
  await app.ready();
  return { app, db };
}

async function bootstrap(app) {
  const res = await app.inject({ method: 'POST', url: '/v1/bootstrap', payload: { device_name: 'test' } });
  assert.equal(res.statusCode, 200);
  return res.json();
}

const auth = (k) => ({ authorization: `Bearer ${k}` });

const putColor = (app, key, tag, color, extra = {}) =>
  app.inject({ method: 'PUT', url: '/v1/tag-colors', headers: auth(key), payload: { tag, color, ...extra } });

const getColors = (app, key) =>
  app.inject({ method: 'GET', url: '/v1/tag-colors', headers: auth(key) });

// ---------------------------------------------------------------- unit

test('normalizeColor accepts #RRGGBB only and upper-cases it', () => {
  assert.equal(normalizeColor('#aabbcc'), '#AABBCC');
  assert.equal(normalizeColor('  #0F0F0F '), '#0F0F0F');
  assert.equal(normalizeColor('#abc'), null);
  assert.equal(normalizeColor('#GGGGGG'), null);
  assert.equal(normalizeColor('aabbcc'), null);
  assert.equal(normalizeColor('#aabbccdd'), null);
  assert.equal(normalizeColor(123), null);
  assert.equal(normalizeColor(null), null);
});

test('tagColorFieldErrors: missing tag, long tag, bad colour; null colour is valid', () => {
  assert.equal(tagColorFieldErrors({ tag: 'درس', color: '#2563EB' }).length, 0);
  assert.equal(tagColorFieldErrors({ tag: 'درس', color: null }).length, 0);
  assert.equal(tagColorFieldErrors({ tag: '', color: '#2563EB' })[0].reason, 'required');
  assert.equal(tagColorFieldErrors({ tag: 'x'.repeat(101), color: '#2563EB' })[0].reason, 'too_long');
  const bad = tagColorFieldErrors({ tag: 'درس', color: 'red' });
  assert.equal(bad.length, 1);
  assert.equal(bad[0].field, 'color');
  assert.equal(bad[0].reason, 'invalid_hex');
});

// ---------------------------------------------------------------- routes

test('PUT sets, GET returns, PUT null clears', async () => {
  const { app } = await mk();
  const { api_key } = await bootstrap(app);

  const set = await putColor(app, api_key, 'درس', '#2563eb');
  assert.equal(set.statusCode, 200);
  assert.equal(set.json().applied, true);
  assert.equal(set.json().color, '#2563EB');

  const got = await getColors(app, api_key);
  assert.equal(got.statusCode, 200);
  assert.deepEqual(got.json().colors, { 'درس': '#2563EB' });
  assert.equal(got.json().tag_colors.length, 1);
  assert.equal(got.json().tag_colors[0].tag, 'درس');
  assert.ok(got.json().tag_colors[0].updatedAt > 0);

  const cleared = await putColor(app, api_key, 'درس', null);
  assert.equal(cleared.statusCode, 200);
  assert.equal(cleared.json().applied, true);
  assert.equal(cleared.json().color, null);

  // Cleared, not deleted: the tombstone is still there so the removal syncs.
  const after = await getColors(app, api_key);
  assert.deepEqual(after.json().colors, {});
  assert.equal(after.json().tag_colors.length, 1);
  assert.equal(after.json().tag_colors[0].color, null);
  await app.close();
});

test('PUT rejects a malformed hex with 400 and leaves the map untouched', async () => {
  const { app } = await mk();
  const { api_key } = await bootstrap(app);

  for (const bad of ['red', '#12345', '#1234567', 'rgb(1,2,3)', '#ZZZZZZ']) {
    const r = await putColor(app, api_key, 'درس', bad);
    assert.equal(r.statusCode, 400, `expected 400 for ${bad}`);
    assert.equal(r.json().error, 'invalid_input');
    assert.equal(r.json().fields[0].field, 'color');
  }
  const empty = await putColor(app, api_key, '', '#2563EB');
  assert.equal(empty.statusCode, 400);
  assert.equal(empty.json().fields[0].reason, 'required');

  assert.deepEqual((await getColors(app, api_key)).json().colors, {});
  await app.close();
});

test('two users never see or overwrite each other’s tag colours', async () => {
  const { app } = await mk();
  const a = await bootstrap(app);
  const b = await bootstrap(app);

  await putColor(app, a.api_key, 'درس', '#EF4444');
  await putColor(app, a.api_key, 'خانه', '#22C55E');
  await putColor(app, b.api_key, 'درس', '#2563EB');

  assert.deepEqual((await getColors(app, a.api_key)).json().colors, { 'درس': '#EF4444', 'خانه': '#22C55E' });
  assert.deepEqual((await getColors(app, b.api_key)).json().colors, { 'درس': '#2563EB' });

  // B clearing "درس" must not touch A's identical tag name.
  await putColor(app, b.api_key, 'درس', null);
  assert.equal((await getColors(app, a.api_key)).json().colors['درس'], '#EF4444');

  // And A's tag never appears in B's sync payload.
  const pullB = await app.inject({
    method: 'POST', url: '/v1/sync/pull', headers: auth(b.api_key), payload: { since: 0, limit: 100 },
  });
  assert.equal(pullB.json().tag_color_map['خانه'], undefined);
  assert.equal(pullB.json().tag_color_map['درس'], undefined);
  await app.close();
});

test('no auth or a read-only scope cannot write colours', async () => {
  const { app } = await mk();
  const { api_key } = await bootstrap(app);

  const anon = await app.inject({ method: 'PUT', url: '/v1/tag-colors', payload: { tag: 'x', color: '#123456' } });
  assert.equal(anon.statusCode, 401);

  const ro = await app.inject({
    method: 'POST', url: '/v1/api-keys', headers: auth(api_key), payload: { scopes: 'read' },
  });
  const roKey = ro.json().api_key;
  const denied = await app.inject({
    method: 'PUT', url: '/v1/tag-colors', headers: auth(roKey), payload: { tag: 'x', color: '#123456' },
  });
  assert.equal(denied.statusCode, 403);
  assert.equal((await getColors(app, roKey)).statusCode, 200); // read is fine
  await app.close();
});

// ---------------------------------------------------------------- sync

test('colours ride the existing sync pull/push cycle', async () => {
  const { app } = await mk();
  const { api_key } = await bootstrap(app);

  // push: colours accepted next to tasks in one request
  const push = await app.inject({
    method: 'POST', url: '/v1/sync/push', headers: auth(api_key),
    payload: {
      tasks: [{ id: 't1', title: 'تمرین', tags: ['درس'] }],
      tag_colors: [{ tag: 'درس', color: '#7C3AED' }, { tag: 'خانه', color: '#F59E0B' }],
    },
  });
  assert.equal(push.statusCode, 200);
  assert.equal(push.json().results[0].applied, true);
  assert.equal(push.json().tag_color_results.length, 2);
  assert.ok(push.json().tag_color_results.every((r) => r.applied));
  assert.deepEqual(push.json().tag_color_map, { 'درس': '#7C3AED', 'خانه': '#F59E0B' });

  // pull: same colours come back, both as a versioned list and a plain map
  const pull = await app.inject({
    method: 'POST', url: '/v1/sync/pull', headers: auth(api_key), payload: { since: 0, limit: 100 },
  });
  const body = pull.json();
  assert.equal(body.tasks.length, 1);
  assert.deepEqual(body.tag_color_map, { 'درس': '#7C3AED', 'خانه': '#F59E0B' });
  const entry = body.tag_colors.find((c) => c.tag === 'درس');
  assert.equal(entry.color, '#7C3AED');
  assert.ok(entry.updatedAt > 0);

  // push accepts the map form too, and a null clears through the same path
  const pushMap = await app.inject({
    method: 'POST', url: '/v1/sync/push', headers: auth(api_key),
    payload: { tasks: [], tag_colors: { 'درس': '#10B981', 'خانه': null } },
  });
  assert.equal(pushMap.statusCode, 200);
  assert.deepEqual(pushMap.json().tag_color_map, { 'درس': '#10B981' });
  await app.close();
});

test('per-tag LWW: an older stamp loses, a newer one wins, a tie is skipped', async () => {
  const { app } = await mk();
  const { api_key } = await bootstrap(app);

  await app.inject({
    method: 'PUT', url: '/v1/tag-colors', headers: auth(api_key),
    payload: { tag: 'درس', color: '#EF4444', updatedAt: 5_000 },
  });

  const older = await app.inject({
    method: 'PUT', url: '/v1/tag-colors', headers: auth(api_key),
    payload: { tag: 'درس', color: '#22C55E', updatedAt: 4_000 },
  });
  assert.equal(older.json().applied, false);
  assert.equal(older.json().reason, 'stale');
  assert.equal(older.json().color, '#EF4444', 'server returns the winning colour so the client can correct');

  const tie = await app.inject({
    method: 'PUT', url: '/v1/tag-colors', headers: auth(api_key),
    payload: { tag: 'درس', color: '#22C55E', updatedAt: 5_000 },
  });
  assert.equal(tie.json().applied, false);

  const newer = await app.inject({
    method: 'PUT', url: '/v1/tag-colors', headers: auth(api_key),
    payload: { tag: 'درس', color: '#22C55E', updatedAt: 6_000 },
  });
  assert.equal(newer.json().applied, true);
  assert.equal(newer.json().color, '#22C55E');
  assert.equal(newer.json().updatedAt, 6_000);

  // Per tag, not per map: touching one tag leaves the other alone.
  await putColor(app, api_key, 'خانه', '#3B82F6');
  assert.deepEqual((await getColors(app, api_key)).json().colors, { 'درس': '#22C55E', 'خانه': '#3B82F6' });
  await app.close();
});

test('batch PUT colours: one bad entry is skipped with a reason, the rest apply', async () => {
  const { app } = await mk();
  const { api_key } = await bootstrap(app);

  const r = await app.inject({
    method: 'PUT', url: '/v1/tag-colors', headers: auth(api_key),
    payload: {
      colors: [
        { tag: 'درس', color: '#2563EB' },
        { tag: 'بد', color: 'not-a-colour' },
        { tag: '', color: '#2563EB' },
        { tag: 'خانه', color: '#22C55E' },
      ],
    },
  });
  assert.equal(r.statusCode, 200);
  const results = r.json().results;
  assert.equal(results[0].applied, true);
  assert.equal(results[1].applied, false);
  assert.equal(results[1].reason, 'invalid_input');
  assert.equal(results[2].fields[0].reason, 'required');
  assert.equal(results[3].applied, true);
  assert.deepEqual(r.json().colors, { 'درس': '#2563EB', 'خانه': '#22C55E' });

  const big = await app.inject({
    method: 'PUT', url: '/v1/tag-colors', headers: auth(api_key),
    payload: { colors: Array.from({ length: 1001 }, (_, i) => ({ tag: `t${i}`, color: '#123456' })) },
  });
  assert.equal(big.statusCode, 400);
  assert.equal(big.json().error, 'batch_too_large');
  await app.close();
});

test('sync/push with a stale colour keeps the server’s newer value', async () => {
  const { app } = await mk();
  const { api_key } = await bootstrap(app);

  await app.inject({
    method: 'PUT', url: '/v1/tag-colors', headers: auth(api_key),
    payload: { tag: 'درس', color: '#EF4444', updatedAt: 9_000 },
  });
  const push = await app.inject({
    method: 'POST', url: '/v1/sync/push', headers: auth(api_key),
    payload: { tasks: [], tag_colors: [{ tag: 'درس', color: '#000000', updatedAt: 1_000 }] },
  });
  assert.equal(push.statusCode, 200);
  assert.equal(push.json().tag_color_results[0].applied, false);
  assert.equal(push.json().tag_color_results[0].reason, 'stale');
  assert.deepEqual(push.json().tag_color_map, { 'درس': '#EF4444' });
  await app.close();
});

test('tag colours survive a restart (they live in the database, not memory)', async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'yadkar-tag-persist-'));
  const dbPath = path.join(dir, 't.db');
  const db1 = openDb(dbPath);
  const first = buildServer({ db: db1, logger: false, rateMax: 1000 });
  await first.app.ready();
  const user = await bootstrap(first.app);
  await putColor(first.app, user.api_key, 'درس', '#0EA5E9');
  await first.app.close();
  db1.close();

  const db2 = openDb(dbPath);
  const second = buildServer({ db: db2, logger: false, rateMax: 1000 });
  await second.app.ready();
  const again = await getColors(second.app, user.api_key);
  assert.deepEqual(again.json().colors, { 'درس': '#0EA5E9' });
  await second.app.close();
  db2.close();
});
