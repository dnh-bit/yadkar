import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { buildServer } from '../src/index.js';
import { openDb } from '../src/db.js';
import { taskFieldErrors, batchTooLarge, LIMITS } from '../src/validation.js';

async function mk(extra = {}) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'yadkar-sec-'));
  const db = openDb(path.join(dir, 't.db'));
  const { app } = buildServer({ db, logger: false, rateMax: 1000, ...extra });
  await app.ready();
  return { app, db };
}

async function bootstrap(app, payload = { device_name: 'test' }) {
  const res = await app.inject({ method: 'POST', url: '/v1/bootstrap', payload });
  assert.equal(res.statusCode, 200);
  return res.json();
}

// 1) bootstrap must never adopt a client-supplied identity
test('bootstrap ignores client user_id/device_id and never grants access to an existing account', async () => {
  const { app } = await mk();
  const victim = await bootstrap(app);
  const victimTask = await app.inject({
    method: 'POST', url: '/v1/tasks',
    headers: { authorization: `Bearer ${victim.api_key}` },
    payload: { id: 'secret-1', title: 'victim only' },
  });
  assert.equal(victimTask.statusCode, 201);

  // Forge bootstrap with the victim's user_id and device_id.
  const forged = await app.inject({
    method: 'POST', url: '/v1/bootstrap',
    payload: { user_id: victim.user_id, device_id: victim.device_id, device_name: 'attacker' },
  });
  assert.equal(forged.statusCode, 200);
  const f = forged.json();

  assert.notEqual(f.user_id, victim.user_id, 'forged bootstrap must not reuse the victim user');
  assert.notEqual(f.device_id, victim.device_id, 'forged bootstrap must not reuse the victim device');
  assert.notEqual(f.api_key, victim.api_key);

  // The new key belongs to a fresh account: no trace of the victim's data.
  const me = await app.inject({ method: 'GET', url: '/v1/me', headers: { authorization: `Bearer ${f.api_key}` } });
  assert.equal(me.json().user_id, f.user_id);
  const list = await app.inject({ method: 'GET', url: '/v1/tasks', headers: { authorization: `Bearer ${f.api_key}` } });
  assert.equal(list.json().tasks.length, 0);
  const direct = await app.inject({ method: 'GET', url: '/v1/tasks/secret-1', headers: { authorization: `Bearer ${f.api_key}` } });
  assert.equal(direct.statusCode, 404);

  // Same with a completely bogus but well-formed uuid.
  const other = (await bootstrap(app, { user_id: '11111111-1111-4111-8111-111111111111' })).user_id;
  assert.notEqual(other, '11111111-1111-4111-8111-111111111111');
  assert.match(other, /^[0-9a-f-]{36}$/i);
  await app.close();
});

// 2) trustProxy limited to loopback => per-IP buckets come from X-Forwarded-For
test('bootstrap rate limit buckets per X-Forwarded-For when the peer is loopback', async () => {
  const { app } = await mk({ bootstrapMax: 2, bootstrapWindowMs: 60_000 });

  // Two hits from A, one from B: each IP has its own bucket.
  for (const ip of ['203.0.113.7', '203.0.113.7', '198.51.100.9']) {
    const r = await app.inject({
      method: 'POST', url: '/v1/bootstrap',
      remoteAddress: '127.0.0.1',
      headers: { 'x-forwarded-for': ip },
      payload: {},
    });
    assert.equal(r.statusCode, 200, `ip ${ip} should stay under its own limit`);
  }
  // Third hit from A exceeds its own bucket only.
  const a3 = await app.inject({
    method: 'POST', url: '/v1/bootstrap', remoteAddress: '127.0.0.1',
    headers: { 'x-forwarded-for': '203.0.113.7' }, payload: {},
  });
  assert.equal(a3.statusCode, 429);
  // B still fine on its second hit.
  const b2 = await app.inject({
    method: 'POST', url: '/v1/bootstrap', remoteAddress: '127.0.0.1',
    headers: { 'x-forwarded-for': '198.51.100.9' }, payload: {},
  });
  assert.equal(b2.statusCode, 200);
  await app.close();
});

test('without X-Forwarded-For the peer address is used (previous behaviour preserved)', async () => {
  const { app } = await mk({ bootstrapMax: 1, bootstrapWindowMs: 60_000 });
  const first = await app.inject({ method: 'POST', url: '/v1/bootstrap', remoteAddress: '127.0.0.1', payload: {} });
  assert.equal(first.statusCode, 200);
  const second = await app.inject({ method: 'POST', url: '/v1/bootstrap', remoteAddress: '127.0.0.1', payload: {} });
  assert.equal(second.statusCode, 429);
  await app.close();
});

test('a non-loopback peer cannot spoof X-Forwarded-For into its own bucket', async () => {
  const { app } = await mk({ bootstrapMax: 1, bootstrapWindowMs: 60_000 });
  const h1 = { 'x-forwarded-for': '203.0.113.1' };
  const h2 = { 'x-forwarded-for': '203.0.113.2' };
  const a = await app.inject({ method: 'POST', url: '/v1/bootstrap', remoteAddress: '192.0.2.50', headers: h1, payload: {} });
  assert.equal(a.statusCode, 200);
  const b = await app.inject({ method: 'POST', url: '/v1/bootstrap', remoteAddress: '192.0.2.50', headers: h2, payload: {} });
  assert.equal(b.statusCode, 429, 'header must be ignored: both requests share the real peer bucket');
  await app.close();
});

// 3) input caps
test('validation unit: each field cap and tag rules', () => {
  assert.equal(taskFieldErrors({ title: 'a'.repeat(LIMITS.title) }).length, 0);
  assert.equal(taskFieldErrors({ title: 'a'.repeat(LIMITS.title + 1) })[0].field, 'title');
  assert.equal(taskFieldErrors({ notes: 'a'.repeat(LIMITS.notes + 1) })[0].field, 'notes');
  assert.equal(taskFieldErrors({ project: 'a'.repeat(LIMITS.project + 1) })[0].field, 'project');
  assert.equal(taskFieldErrors({ id: 'a'.repeat(LIMITS.id + 1) })[0].field, 'id');
  assert.equal(taskFieldErrors({ tags: ['a'.repeat(LIMITS.tag + 1)] })[0].reason, 'too_long');
  assert.equal(taskFieldErrors({ tags: Array.from({ length: LIMITS.tags + 1 }, (_, i) => `t${i}`) })[0].reason, 'too_many');
  assert.equal(taskFieldErrors({ tags: 'nope' })[0].reason, 'must_be_array');
  assert.equal(taskFieldErrors({}).length, 0);
  assert.equal(batchTooLarge(new Array(LIMITS.batchItems + 1).fill({})), true);
  assert.equal(batchTooLarge(new Array(LIMITS.batchItems).fill({})), false);
});

test('single-task routes reject oversized payloads with 400', async () => {
  const { app } = await mk();
  const b = await bootstrap(app);
  const h = { authorization: `Bearer ${b.api_key}` };

  const big = await app.inject({ method: 'POST', url: '/v1/tasks', headers: h, payload: { id: 'big', title: 'x'.repeat(200_000) } });
  assert.equal(big.statusCode, 400);
  assert.equal(big.json().error, 'invalid_input');
  assert.equal(big.json().fields[0].field, 'title');

  const okTask = await app.inject({ method: 'POST', url: '/v1/tasks', headers: h, payload: { id: 'ok', title: 'x'.repeat(LIMITS.title) } });
  assert.equal(okTask.statusCode, 201);

  const badPut = await app.inject({ method: 'PUT', url: '/v1/tasks/ok', headers: h, payload: { notes: 'y'.repeat(LIMITS.notes + 1) } });
  assert.equal(badPut.statusCode, 400);
  assert.equal(badPut.json().fields[0].field, 'notes');

  // The rejected update must not have mutated the row.
  const got = await app.inject({ method: 'GET', url: '/v1/tasks/ok', headers: h });
  assert.equal(got.json().task.notes ?? '', '');
  await app.close();
});

test('push/bulk skip the offending item and keep the rest', async () => {
  const { app } = await mk();
  const b = await bootstrap(app);
  const h = { authorization: `Bearer ${b.api_key}` };

  const push = await app.inject({
    method: 'POST', url: '/v1/sync/push', headers: h,
    payload: {
      tasks: [
        { id: 'good-1', title: 'fine' },
        { id: 'bad-1', title: 'x'.repeat(200_000) },
        { id: 'good-2', title: 'also fine' },
      ],
    },
  });
  assert.equal(push.statusCode, 200);
  const r = push.json().results;
  assert.equal(r.length, 3);
  assert.equal(r[0].applied, true);
  assert.equal(r[1].applied, false);
  assert.equal(r[1].reason, 'invalid_input');
  assert.equal(r[1].fields[0].field, 'title');
  assert.equal(r[2].applied, true);

  const bulk = await app.inject({
    method: 'POST', url: '/v1/tasks/bulk', headers: h,
    payload: { operations: [{ op: 'upsert', task: { id: 'bulk-1', title: 'ok' } }, { op: 'upsert', task: { id: 'bulk-2', project: 'p'.repeat(LIMITS.project + 1) } }] },
  });
  assert.equal(bulk.statusCode, 200);
  const br = bulk.json().results;
  assert.equal(br[0].applied, true);
  assert.equal(br[1].applied, false);
  assert.equal(br[1].fields[0].field, 'project');

  const list = await app.inject({ method: 'GET', url: '/v1/tasks', headers: h });
  const ids = list.json().tasks.map((t) => t.id).sort();
  assert.deepEqual(ids, ['bulk-1', 'good-1', 'good-2']);
  await app.close();
});

test('oversized batches are refused with 400 batch_too_large', async () => {
  const { app } = await mk();
  const b = await bootstrap(app);
  const h = { authorization: `Bearer ${b.api_key}` };
  const many = Array.from({ length: LIMITS.batchItems + 1 }, (_, i) => ({ id: `n${i}`, title: 't' }));
  const push = await app.inject({ method: 'POST', url: '/v1/sync/push', headers: h, payload: { tasks: many } });
  assert.equal(push.statusCode, 400);
  assert.equal(push.json().error, 'batch_too_large');
  const bulk = await app.inject({
    method: 'POST', url: '/v1/tasks/bulk', headers: h,
    payload: { operations: many.map((t) => ({ op: 'upsert', task: t })) },
  });
  assert.equal(bulk.statusCode, 400);
  assert.equal(bulk.json().error, 'batch_too_large');
  await app.close();
});

test('invalid timestamps fall back to now and id-less pushes get a UUID', async () => {
  const { app } = await mk();
  const b = await bootstrap(app);
  const h = { authorization: `Bearer ${b.api_key}` };
  const before = Date.now();

  const res = await app.inject({
    method: 'POST', url: '/v1/sync/push', headers: h,
    payload: {
      tasks: [
        { id: 'ts-1', title: 'bad ts', created_at: 'not-a-date', updated_at: 'NaN' },
        { title: 'no id at all' },
        { id: 'undefined', title: 'literal undefined id' },
      ],
    },
  });
  assert.equal(res.statusCode, 200);
  const r = res.json().results;
  assert.equal(r[0].applied, true);

  const list = await app.inject({ method: 'GET', url: '/v1/tasks', headers: h });
  const tasks = list.json().tasks;
  const ts1 = tasks.find((t) => t.id === 'ts-1');
  assert.ok(ts1.createdAt >= before && ts1.createdAt <= Date.now() + 1000, 'createdAt must be a real timestamp');
  assert.ok(Number.isFinite(ts1.updatedAt));
  assert.ok(!tasks.some((t) => t.id === 'undefined'), 'literal "undefined" id must not be stored');
  assert.equal(tasks.length, 3);
  const uuidish = tasks.filter((t) => /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(t.id));
  assert.equal(uuidish.length, 2, 'both id-less tasks got distinct UUIDs');
  await app.close();
});

// 5) /v1/tasks/today honours utc_offset_minutes
test('backup script creates 600 backups', () => {
  const script = fs.readFileSync(new URL('../deploy/backup-sqlite.sh', import.meta.url), 'utf8');
  assert.match(script, /umask 077/);
  assert.match(script, /chmod 600 "\$TMP"/);
  assert.match(script, /chmod 600 "\$TMP\.gz"/);
});
test('today honours utc_offset_minutes and clamps out-of-range values', async () => {
  const { app } = await mk();
  const b = await bootstrap(app);
  const h = { authorization: `Bearer ${b.api_key}` };

  const now = Date.now();
  const day = 86_400_000;
  // A due time that is yesterday-in-UTC but today at +03:30, i.e. within the
  // +/- offset window the route is supposed to respect.
  const t = await app.inject({
    method: 'POST', url: '/v1/tasks', headers: h,
    payload: { id: 'off-1', title: 'offset test', due_millis: now, has_time: true },
  });
  assert.equal(t.statusCode, 201);

  const base = await app.inject({ method: 'GET', url: '/v1/tasks/today', headers: h });
  assert.equal(base.statusCode, 200);
  assert.equal(base.json().range.utc_offset_minutes, 0);
  const baseSpan = base.json().range.to - base.json().range.from;
  assert.equal(baseSpan, day);

  const plus = await app.inject({ method: 'GET', url: '/v1/tasks/today?utc_offset_minutes=210', headers: h });
  assert.equal(plus.statusCode, 200);
  const r = plus.json().range;
  assert.equal(r.utc_offset_minutes, 210);
  assert.equal(r.to - r.from, day);
  // Window is shifted by exactly the offset, still aligned to local midnight.
  assert.equal((r.from + 210 * 60_000) % day, 0);

  const clamped = await app.inject({ method: 'GET', url: '/v1/tasks/today?utc_offset_minutes=99999', headers: h });
  assert.equal(clamped.json().range.utc_offset_minutes, 840);
  const clampedLow = await app.inject({ method: 'GET', url: '/v1/tasks/today?utc_offset_minutes=-99999', headers: h });
  assert.equal(clampedLow.json().range.utc_offset_minutes, -840);

  // The task due "now" is inside every plausible local day window.
  assert.ok(plus.json().tasks.some((x) => x.id === 'off-1'));
  await app.close();
});

// 4) backup script permissions
