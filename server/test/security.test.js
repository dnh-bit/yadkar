import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { buildServer } from '../src/index.js';
import { openDb } from '../src/db.js';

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
