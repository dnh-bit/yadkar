import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { buildServer } from '../src/index.js';
import { openDb } from '../src/db.js';

async function mk() {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'yadkar-api-'));
  const db = openDb(path.join(dir, 't.db'));
  const { app } = buildServer({ db, logger: false, rateMax: 1000 });
  await app.ready();
  return { app, db };
}

async function bootstrap(app) {
  const res = await app.inject({ method: 'POST', url: '/v1/bootstrap', payload: { device_name: 'test' } });
  assert.equal(res.statusCode, 200);
  return res.json();
}

test('bootstrap + auth + me', async () => {
  const { app } = await mk();
  const b = await bootstrap(app);
  assert.ok(b.api_key.startsWith('yk_'));
  const me = await app.inject({ method: 'GET', url: '/v1/me', headers: { authorization: `Bearer ${b.api_key}` } });
  assert.equal(me.statusCode, 200);
  assert.equal(me.json().user_id, b.user_id);
  const bad = await app.inject({ method: 'GET', url: '/v1/me', headers: { authorization: 'Bearer yk_bad' } });
  assert.equal(bad.statusCode, 401);
  await app.close();
});

test('scope enforcement: read key cannot write', async () => {
  const { app } = await mk();
  const b = await bootstrap(app);
  const k = await app.inject({ method: 'POST', url: '/v1/api-keys', headers: { authorization: `Bearer ${b.api_key}`, 'idempotency-key': 'k1' }, payload: { scopes: 'read' } });
  assert.equal(k.statusCode, 201);
  const readKey = k.json().api_key;
  const w = await app.inject({ method: 'POST', url: '/v1/tasks', headers: { authorization: `Bearer ${readKey}` }, payload: { title: 'x' } });
  assert.equal(w.statusCode, 403);
  const r = await app.inject({ method: 'GET', url: '/v1/tasks', headers: { authorization: `Bearer ${readKey}` } });
  assert.equal(r.statusCode, 200);
  await app.close();
});

test('idempotency-key replays same response for create', async () => {
  const { app } = await mk();
  const b = await bootstrap(app);
  const h = { authorization: `Bearer ${b.api_key}`, 'idempotency-key': 'same-1' };
  const a = await app.inject({ method: 'POST', url: '/v1/tasks', headers: h, payload: { id: 't1', title: 'A' } });
  const bdy = a.json();
  const c = await app.inject({ method: 'POST', url: '/v1/tasks', headers: h, payload: { id: 't1', title: 'A' } });
  assert.equal(c.statusCode, a.statusCode);
  assert.deepEqual(c.json(), bdy);
  const list = await app.inject({ method: 'GET', url: '/v1/tasks', headers: { authorization: `Bearer ${b.api_key}` } });
  assert.equal(list.json().tasks.length, 1);
  await app.close();
});

test('pagination on tasks list', async () => {
  const { app } = await mk();
  const b = await bootstrap(app);
  const auth = { authorization: `Bearer ${b.api_key}` };
  for (let i = 0; i < 5; i++) {
    await app.inject({ method: 'POST', url: '/v1/tasks', headers: { ...auth, 'idempotency-key': `p${i}` }, payload: { id: `t${i}`, title: `T${i}`, updatedAt: 100 + i } });
  }
  const p1 = await app.inject({ method: 'GET', url: '/v1/tasks?limit=2&offset=0', headers: auth });
  const p2 = await app.inject({ method: 'GET', url: '/v1/tasks?limit=2&offset=2', headers: auth });
  assert.equal(p1.json().tasks.length, 2);
  assert.equal(p1.json().page.total, 5);
  assert.equal(p1.json().page.has_more, true);
  assert.equal(p2.json().tasks.length, 2);
  assert.equal(p2.json().page.has_more, true);
  await app.close();
});

test('today/overdue/range filters', async () => {
  const { app } = await mk();
  const b = await bootstrap(app);
  const auth = { authorization: `Bearer ${b.api_key}` };
  const now = Date.now();
  const start = new Date(); start.setHours(0,0,0,0);
  const todayMs = start.getTime() + 12 * 3600 * 1000;
  await app.inject({ method: 'POST', url: '/v1/tasks', headers: auth, payload: { id: 'over', title: 'old', dueMillis: now - 86400000, updatedAt: now } });
  await app.inject({ method: 'POST', url: '/v1/tasks', headers: auth, payload: { id: 'tod', title: 'today', dueMillis: todayMs, updatedAt: now + 1 } });
  const over = await app.inject({ method: 'GET', url: '/v1/tasks/overdue', headers: auth });
  assert.equal(over.json().tasks.some(t => t.id === 'over'), true);
  const tod = await app.inject({ method: 'GET', url: '/v1/tasks/today', headers: auth });
  assert.equal(tod.json().tasks.some(t => t.id === 'tod'), true);
  await app.close();
});

test('bulk operations and reminders', async () => {
  const { app } = await mk();
  const b = await bootstrap(app);
  const auth = { authorization: `Bearer ${b.api_key}` };
  const rem = await app.inject({ method: 'POST', url: '/v1/reminders', headers: { ...auth, 'idempotency-key': 'r1' }, payload: { title: 'R', remind_at: Date.now() + 3600000 } });
  assert.equal(rem.statusCode, 201);
  const rid = rem.json().task.id;
  const bulk = await app.inject({ method: 'POST', url: '/v1/tasks/bulk', headers: auth, payload: { operations: [{ op: 'complete', id: rid }, { op: 'upsert', task: { id: 'n1', title: 'N' } }] } });
  assert.equal(bulk.statusCode, 200);
  assert.equal(bulk.json().results.length, 2);
  const list = await app.inject({ method: 'GET', url: '/v1/tasks?done=true', headers: auth });
  assert.equal(list.json().tasks.some(t => t.id === rid), true);
  await app.close();
});

test('openapi spec served', async () => {
  const { app } = await mk();
  const res = await app.inject({ method: 'GET', url: '/v1/openapi.json' });
  assert.equal(res.statusCode, 200);
  const spec = res.json();
  assert.equal(spec.openapi, '3.0.3');
  assert.ok(spec.paths['/tasks']);
  assert.ok(spec.paths['/api-keys']);
  await app.close();
});
