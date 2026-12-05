import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { buildServer } from '../src/index.js';
import { openDb } from '../src/db.js';

/**
 * A task must have a title.
 *
 * The server accepted `{"title": ""}`, so a blank card could be created through the
 * API and would then show as an empty row in the app — the live probe against the
 * public server reproduced it. The rule is applied on the single-task routes only,
 * and against the raw payload: an update that omits the title keeps the stored one,
 * and a row that was already blank can still be edited field by field.
 */
async function mk() {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'yadkar-title-'));
  const db = openDb(path.join(dir, 't.db'));
  const { app } = buildServer({ db, logger: false, rateMax: 1000 });
  await app.ready();
  const b = (await app.inject({ method: 'POST', url: '/v1/bootstrap', payload: {} })).json();
  return { app, headers: { authorization: `Bearer ${b.api_key}` } };
}

test('creating a task with a blank title is rejected', async () => {
  const { app, headers } = await mk();
  for (const title of ['', '   ', '\n\t ']) {
    const res = await app.inject({ method: 'POST', url: '/v1/tasks', headers, payload: { title } });
    assert.equal(res.statusCode, 400, `title ${JSON.stringify(title)} must be rejected`);
    assert.equal(res.json().error, 'invalid_input');
    assert.deepEqual(res.json().fields[0], { field: 'title', reason: 'required' });
  }
  const ok = await app.inject({ method: 'POST', url: '/v1/tasks', headers, payload: { title: 'خرید نان' } });
  assert.equal(ok.statusCode, 201);
  await app.close();
});

test('creating a task with no title at all is rejected', async () => {
  const { app, headers } = await mk();
  const res = await app.inject({ method: 'POST', url: '/v1/tasks', headers, payload: { notes: 'فقط یادداشت' } });
  assert.equal(res.statusCode, 400);
  assert.equal(res.json().fields[0].field, 'title');
  await app.close();
});

test('an update without a title keeps the stored one', async () => {
  const { app, headers } = await mk();
  await app.inject({
    method: 'POST',
    url: '/v1/tasks',
    headers,
    payload: { id: 'p1', title: 'عنوان اصلی', notes: 'قبل' },
  });
  const res = await app.inject({
    method: 'PUT',
    url: '/v1/tasks/p1',
    headers,
    payload: { notes: 'بعد' },
  });
  assert.equal(res.statusCode, 200);
  assert.equal(res.json().task.title, 'عنوان اصلی');
  assert.equal(res.json().task.notes, 'بعد');
  await app.close();
});

test('clearing the title through an update is rejected', async () => {
  const { app, headers } = await mk();
  await app.inject({ method: 'POST', url: '/v1/tasks', headers, payload: { id: 'p2', title: 'عنوان' } });
  const res = await app.inject({ method: 'PUT', url: '/v1/tasks/p2', headers, payload: { title: '  ' } });
  assert.equal(res.statusCode, 400);
  assert.equal(res.json().fields[0].field, 'title');
  // And the stored row is untouched.
  const get = await app.inject({ method: 'GET', url: '/v1/tasks/p2', headers });
  assert.equal(get.json().task.title, 'عنوان');
  await app.close();
});

test('a legacy blank title can still be edited through a push', async () => {
  const { app, headers } = await mk();
  const now = Date.now();
  // sync/push is unchanged: old rows with empty titles keep syncing.
  const push = await app.inject({
    method: 'POST',
    url: '/v1/sync/push',
    headers,
    payload: { tasks: [{ id: 'old', title: '', updatedAt: now, createdAt: now }] },
  });
  assert.equal(push.statusCode, 200);
  assert.equal(push.json().results[0].applied, true);

  // Editing another field of that row must not trip the new rule.
  const put = await app.inject({
    method: 'PUT',
    url: '/v1/tasks/old',
    headers,
    payload: { notes: 'یادداشت تازه' },
  });
  assert.equal(put.statusCode, 200);
  assert.equal(put.json().task.notes, 'یادداشت تازه');
  await app.close();
});
