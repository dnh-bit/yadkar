import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { buildServer } from '../src/index.js';
import { openDb } from '../src/db.js';

/**
 * A page boundary must never swallow rows that share a timestamp.
 *
 * Restoring a backup or importing a batch stamps hundreds of tasks with the same
 * millisecond. Paging on `updated_at > since` alone meant the page that ended
 * inside that group advanced the cursor to the group's timestamp, and every
 * remaining row with that timestamp was skipped forever — 100 of 600 tasks in
 * the reproduction below never reached the client.
 */
async function mk() {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'yadkar-page-'));
  const db = openDb(path.join(dir, 't.db'));
  const { app } = buildServer({ db, logger: false, rateMax: 1000 });
  await app.ready();
  const b = (await app.inject({ method: 'POST', url: '/v1/bootstrap', payload: {} })).json();
  const headers = { authorization: `Bearer ${b.api_key}` };
  return { app, headers };
}

/** Drives the pull exactly as the app does: keyset cursor, 500 rows a page. */
async function pullAll(app, headers, body = {}) {
  let since = 0;
  let sinceId = null;
  const seen = new Map();
  for (let page = 0; page < 50; page++) {
    const payload = { since, limit: 500, ...body };
    if (sinceId !== null) payload.since_id = sinceId;
    const res = await app.inject({ method: 'POST', url: '/v1/sync/pull', headers, payload });
    assert.equal(res.statusCode, 200);
    const tasks = res.json().tasks;
    for (const t of tasks) seen.set(t.id, t);
    const next = res.json().next;
    if (tasks.length < 500 || !next) break;
    since = next.since;
    sinceId = next.since_id;
  }
  return seen;
}

test('600 tasks sharing one timestamp all arrive across pages', async () => {
  const { app, headers } = await mk();
  const ts = 1_700_000_000_000;
  const tasks = Array.from({ length: 600 }, (_, i) => ({
    id: `t${String(i).padStart(4, '0')}`,
    title: `task ${i}`,
    updatedAt: ts,
    createdAt: ts,
  }));
  const push = await app.inject({ method: 'POST', url: '/v1/sync/push', headers, payload: { tasks } });
  assert.equal(push.statusCode, 200);
  assert.equal(push.json().results.filter((r) => r.applied).length, 600);

  const seen = await pullAll(app, headers);
  assert.equal(seen.size, 600);
  assert.equal(seen.get('t0599').title, 'task 599');
  await app.close();
});

test('the page cursor points at the last row, not at its timestamp', async () => {
  const { app, headers } = await mk();
  const ts = 1_700_000_000_000;
  await app.inject({
    method: 'POST',
    url: '/v1/sync/push',
    headers,
    payload: {
      tasks: ['a', 'b', 'c'].map((id) => ({ id, title: id, updatedAt: ts, createdAt: ts })),
    },
  });

  const first = (await app.inject({
    method: 'POST',
    url: '/v1/sync/pull',
    headers,
    payload: { since: 0, limit: 2 },
  })).json();
  assert.deepEqual(first.tasks.map((t) => t.id), ['a', 'b']);
  assert.deepEqual(first.next, { since: ts, since_id: 'b' });

  const second = (await app.inject({
    method: 'POST',
    url: '/v1/sync/pull',
    headers,
    payload: { since: first.next.since, since_id: first.next.since_id, limit: 2 },
  })).json();
  assert.deepEqual(second.tasks.map((t) => t.id), ['c']);
  await app.close();
});

test('a pull without since_id keeps the old timestamp-only behaviour', async () => {
  const { app, headers } = await mk();
  const ts = 1_700_000_000_000;
  await app.inject({
    method: 'POST',
    url: '/v1/sync/push',
    headers,
    payload: { tasks: [{ id: 'x', title: 'x', updatedAt: ts, createdAt: ts }] },
  });
  const res = (await app.inject({
    method: 'POST',
    url: '/v1/sync/pull',
    headers,
    payload: { since: ts - 1 },
  })).json();
  assert.equal(res.tasks.length, 1);
  await app.close();
});

test('interleaved timestamps still page cleanly', async () => {
  const { app, headers } = await mk();
  // Groups of 100 per timestamp, three timestamps: boundaries land inside groups
  // on every page at limit=250.
  const tasks = [];
  for (const [g, ts] of [[0, 1_700_000_000_000], [1, 1_700_000_001_000], [2, 1_700_000_002_000]]) {
    for (let i = 0; i < 100; i++) {
      tasks.push({ id: `g${g}-${String(i).padStart(3, '0')}`, title: 't', updatedAt: ts, createdAt: ts });
    }
  }
  await app.inject({ method: 'POST', url: '/v1/sync/push', headers, payload: { tasks } });

  let since = 0;
  let sinceId = null;
  const seen = new Set();
  for (let p = 0; p < 20; p++) {
    const payload = { since, limit: 250 };
    if (sinceId !== null) payload.since_id = sinceId;
    const res = (await app.inject({ method: 'POST', url: '/v1/sync/pull', headers, payload })).json();
    res.tasks.forEach((t) => seen.add(t.id));
    if (!res.next) break;
    since = res.next.since;
    sinceId = res.next.since_id;
  }
  assert.equal(seen.size, 300);
  await app.close();
});
