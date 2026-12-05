import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { buildServer } from '../src/index.js';
import { openDb } from '../src/db.js';

/**
 * A failed request must not burn its Idempotency-Key.
 *
 * The app reuses one deterministic key per push batch and retries with it, so a
 * cached 4xx meant a corrected retry was answered from the cache and the write
 * silently never happened.
 */
async function mk() {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'yadkar-idem-'));
  const db = openDb(path.join(dir, 't.db'));
  const { app } = buildServer({ db, logger: false, rateMax: 1000 });
  await app.ready();
  const b = (await app.inject({ method: 'POST', url: '/v1/bootstrap', payload: {} })).json();
  const headers = (extra = {}) => ({ authorization: `Bearer ${b.api_key}`, ...extra });
  return { app, b, headers };
}

test('a rejected create does not pin its idempotency key', async () => {
  const { app, headers } = await mk();
  const tooLong = await app.inject({
    method: 'POST',
    url: '/v1/tasks',
    headers: headers({ 'idempotency-key': 'retry-me' }),
    payload: { title: 'a'.repeat(3000) },
  });
  assert.equal(tooLong.statusCode, 400);

  // The client fixes the payload and retries with the same key, as a retry should.
  const ok = await app.inject({
    method: 'POST',
    url: '/v1/tasks',
    headers: headers({ 'idempotency-key': 'retry-me' }),
    payload: { title: 'خرید نان' },
  });
  assert.equal(ok.statusCode, 201);
  assert.equal(ok.json().applied, true);

  const list = await app.inject({ method: 'GET', url: '/v1/tasks', headers: headers() });
  assert.equal(list.json().tasks.length, 1);
  await app.close();
});

test('an oversized push batch does not pin its idempotency key', async () => {
  const { app, headers } = await mk();
  const big = await app.inject({
    method: 'POST',
    url: '/v1/sync/push',
    headers: headers({ 'idempotency-key': 'push-1' }),
    payload: { tasks: Array.from({ length: 1001 }, () => ({ title: 'x' })) },
  });
  assert.equal(big.statusCode, 400);

  const ok = await app.inject({
    method: 'POST',
    url: '/v1/sync/push',
    headers: headers({ 'idempotency-key': 'push-1' }),
    payload: { tasks: [{ id: 'real-1', title: 'واقعی' }] },
  });
  assert.equal(ok.statusCode, 200);
  assert.equal(ok.json().results[0].applied, true);
  await app.close();
});

test('a successful write is still replayed from the cache', async () => {
  const { app, headers } = await mk();
  const first = await app.inject({
    method: 'POST',
    url: '/v1/tasks',
    headers: headers({ 'idempotency-key': 'once' }),
    payload: { id: 'same-id', title: 'یک بار' },
  });
  assert.equal(first.statusCode, 201);

  // Same key, different body: the stored response wins, so no second write happens.
  const second = await app.inject({
    method: 'POST',
    url: '/v1/tasks',
    headers: headers({ 'idempotency-key': 'once' }),
    payload: { id: 'same-id', title: 'عنوان دیگر' },
  });
  assert.equal(second.statusCode, 201);
  assert.deepEqual(second.json(), first.json());

  const list = await app.inject({ method: 'GET', url: '/v1/tasks', headers: headers() });
  const items = list.json().tasks;
  assert.equal(items.length, 1);
  assert.equal(items[0].title, 'یک بار');
  await app.close();
});

test('a 404 delete does not pin its key either', async () => {
  const { app, headers } = await mk();
  const missing = await app.inject({
    method: 'DELETE',
    url: '/v1/tasks/nope',
    headers: headers({ 'idempotency-key': 'del-1' }),
  });
  assert.equal(missing.statusCode, 404);

  // Create the task, then the same key must be able to delete it.
  await app.inject({
    method: 'POST',
    url: '/v1/tasks',
    headers: headers(),
    payload: { id: 'nope', title: 'دوباره' },
  });
  const del = await app.inject({
    method: 'DELETE',
    url: '/v1/tasks/nope',
    headers: headers({ 'idempotency-key': 'del-1' }),
  });
  assert.equal(del.statusCode, 200);
  assert.equal(del.json().applied, true);
  await app.close();
});
