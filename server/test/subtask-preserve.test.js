import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { buildServer } from '../src/index.js';
import { openDb } from '../src/db.js';

/**
 * Omitting `subtasks` must not clear a stored checklist.
 *
 * Only the bulk route carried the stored list across a partial update. A plain
 * sync/push — which is what every device that predates the field sends, and what an
 * agent sends when it edits a title — wrote an empty array and destroyed the
 * checklist. `subtasks: null` remains the explicit "no checklist" instruction.
 */
async function mk() {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'yadkar-sub-'));
  const db = openDb(path.join(dir, 't.db'));
  const { app } = buildServer({ db, logger: false, rateMax: 1000 });
  await app.ready();
  const b = (await app.inject({ method: 'POST', url: '/v1/bootstrap', payload: {} })).json();
  return { app, headers: { authorization: `Bearer ${b.api_key}` } };
}

async function get(app, headers, id) {
  const res = await app.inject({ method: 'GET', url: `/v1/tasks/${id}`, headers });
  return res.json().task;
}

test('a push that omits subtasks keeps the stored checklist', async () => {
  const { app, headers } = await mk();
  const now = Date.now();
  await app.inject({
    method: 'POST',
    url: '/v1/sync/push',
    headers,
    payload: {
      tasks: [{
        id: 'k1',
        title: 'اصلی',
        updatedAt: now,
        subtasks: [{ id: 's1', title: 'یکی', done: true }, { id: 's2', title: 'دو', done: false }],
      }],
    },
  });
  assert.equal((await get(app, headers, 'k1')).subtasks.length, 2);

  // The same task arrives again without the field, as an older client would send it.
  await app.inject({
    method: 'POST',
    url: '/v1/sync/push',
    headers,
    payload: { tasks: [{ id: 'k1', title: 'تغییر نام', updatedAt: now + 1000 }] },
  });
  const after = await get(app, headers, 'k1');
  assert.equal(after.title, 'تغییر نام');
  assert.equal(after.subtasks.length, 2, 'checklist must survive a partial update');
  assert.equal(after.subtasks[0].done, true);
  await app.close();
});

test('subtasks: null is still an explicit clear', async () => {
  const { app, headers } = await mk();
  const now = Date.now();
  await app.inject({
    method: 'POST',
    url: '/v1/sync/push',
    headers,
    payload: { tasks: [{ id: 'k2', title: 't', updatedAt: now, subtasks: [{ id: 's1', title: 'one' }] }] },
  });
  assert.equal((await get(app, headers, 'k2')).subtasks.length, 1);

  await app.inject({
    method: 'POST',
    url: '/v1/sync/push',
    headers,
    payload: { tasks: [{ id: 'k2', title: 't', updatedAt: now + 1000, subtasks: null }] },
  });
  assert.equal((await get(app, headers, 'k2')).subtasks.length, 0);
  await app.close();
});

test('an empty array is also an explicit clear', async () => {
  const { app, headers } = await mk();
  const now = Date.now();
  await app.inject({
    method: 'POST',
    url: '/v1/sync/push',
    headers,
    payload: { tasks: [{ id: 'k3', title: 't', updatedAt: now, subtasks: [{ id: 's1', title: 'one' }] }] },
  });
  await app.inject({
    method: 'POST',
    url: '/v1/sync/push',
    headers,
    payload: { tasks: [{ id: 'k3', title: 't', updatedAt: now + 1000, subtasks: [] }] },
  });
  assert.equal((await get(app, headers, 'k3')).subtasks.length, 0);
  await app.close();
});

test('the carry-over does not leak another user\'s checklist', async () => {
  const { app, headers } = await mk();
  const other = (await app.inject({ method: 'POST', url: '/v1/bootstrap', payload: {} })).json();
  const otherHeaders = { authorization: `Bearer ${other.api_key}` };
  const now = Date.now();
  await app.inject({
    method: 'POST',
    url: '/v1/sync/push',
    headers,
    payload: { tasks: [{ id: 'shared', title: 'mine', updatedAt: now, subtasks: [{ id: 's1', title: 'secret' }] }] },
  });
  // The second user pushes the same task id without subtasks.
  await app.inject({
    method: 'POST',
    url: '/v1/sync/push',
    headers: otherHeaders,
    payload: { tasks: [{ id: 'shared', title: 'theirs', updatedAt: now + 1000 }] },
  });
  assert.equal((await get(app, otherHeaders, 'shared')).subtasks.length, 0);
  assert.equal((await get(app, headers, 'shared')).subtasks.length, 1);
  await app.close();
});
