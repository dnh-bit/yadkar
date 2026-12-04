import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { DatabaseSync } from 'node:sqlite';
import { buildServer } from '../src/index.js';
import { openDb } from '../src/db.js';

async function mk() {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'yadkar-iso-'));
  const db = openDb(path.join(dir, 't.db'));
  const { app } = buildServer({ db, logger: false, rateMax: 1000 });
  await app.ready();
  return { app, db, dir };
}

async function user(app, name) {
  const res = await app.inject({ method: 'POST', url: '/v1/bootstrap', payload: { device_name: name } });
  assert.equal(res.statusCode, 200);
  const b = res.json();
  return { ...b, h: { authorization: `Bearer ${b.api_key}` } };
}

const SHARED_ID = 'danahosh-20261205-arvan-results';

test('two users can hold the same task id independently', async () => {
  const { app, db } = await mk();
  const A = await user(app, 'A');
  const B = await user(app, 'B');

  const a = await app.inject({ method: 'POST', url: '/v1/tasks', headers: A.h, payload: { id: SHARED_ID, title: 'A task', updatedAt: 1000, createdAt: 1000 } });
  assert.equal(a.statusCode, 201);
  assert.equal(a.json().applied, true);
  assert.ok(a.json().task, 'A must get a task back');
  assert.equal(a.json().task.title, 'A task');

  const b = await app.inject({ method: 'POST', url: '/v1/tasks', headers: B.h, payload: { id: SHARED_ID, title: 'B task', updatedAt: 2000, createdAt: 2000 } });
  assert.equal(b.statusCode, 201);
  assert.equal(b.json().applied, true);
  assert.ok(b.json().task, 'B must get a task back, not null');
  assert.equal(b.json().task.title, 'B task');

  // each list contains only its own copy
  const la = await app.inject({ method: 'GET', url: '/v1/tasks', headers: A.h });
  const lb = await app.inject({ method: 'GET', url: '/v1/tasks', headers: B.h });
  assert.equal(la.json().tasks.length, 1);
  assert.equal(lb.json().tasks.length, 1);
  assert.equal(la.json().tasks[0].title, 'A task');
  assert.equal(lb.json().tasks[0].title, 'B task');

  // a later push by B must not touch A's row
  await app.inject({ method: 'POST', url: '/v1/tasks', headers: B.h, payload: { id: SHARED_ID, title: 'B task v2', updatedAt: 3000, createdAt: 2000 } });
  const la2 = await app.inject({ method: 'GET', url: '/v1/tasks', headers: A.h });
  assert.equal(la2.json().tasks[0].title, 'A task');

  // status counts stay per user
  const sa = await app.inject({ method: 'GET', url: '/v1/sync/status', headers: A.h });
  const sb = await app.inject({ method: 'GET', url: '/v1/sync/status', headers: B.h });
  assert.equal(sa.json().tasks, 1);
  assert.equal(sb.json().tasks, 1);

  assert.equal(db.prepare('SELECT COUNT(*) c FROM tasks WHERE id=?').get(SHARED_ID).c, 2);
  await app.close();
});

test('GET/PUT/DELETE of a foreign task id is 404 and does not mutate it', async () => {
  const { app, db } = await mk();
  const A = await user(app, 'A');
  const B = await user(app, 'B');
  await app.inject({ method: 'POST', url: '/v1/tasks', headers: A.h, payload: { id: SHARED_ID, title: 'A only', updatedAt: 1000, createdAt: 1000 } });

  const g = await app.inject({ method: 'GET', url: `/v1/tasks/${SHARED_ID}`, headers: B.h });
  assert.equal(g.statusCode, 404);

  const p = await app.inject({ method: 'PUT', url: `/v1/tasks/${SHARED_ID}`, headers: B.h, payload: { title: 'hijacked' } });
  assert.equal(p.statusCode, 404);

  const d = await app.inject({ method: 'DELETE', url: `/v1/tasks/${SHARED_ID}`, headers: B.h });
  assert.equal(d.statusCode, 404);

  // bulk delete/complete of a foreign id reports not_found and leaves it alone
  const bulk = await app.inject({ method: 'POST', url: '/v1/tasks/bulk', headers: B.h, payload: { operations: [{ op: 'delete', id: SHARED_ID }, { op: 'complete', id: SHARED_ID }] } });
  assert.equal(bulk.statusCode, 200);
  for (const r of bulk.json().results) assert.equal(r.applied, false);

  const row = db.prepare('SELECT * FROM tasks WHERE id=? AND user_id=?').get(SHARED_ID, A.user_id);
  assert.equal(row.title, 'A only');
  assert.equal(row.deleted_at, null);
  assert.equal(row.done, 0);
  assert.equal(db.prepare('SELECT COUNT(*) c FROM tasks WHERE id=?').get(SHARED_ID).c, 1);
  assert.equal(db.prepare('SELECT COUNT(*) c FROM tasks WHERE id=? AND user_id=?').get(SHARED_ID, B.user_id).c, 0);
  await app.close();
});

test('sync push/pull keep identical ids apart per user', async () => {
  const { app } = await mk();
  const A = await user(app, 'A');
  const B = await user(app, 'B');

  const pa = await app.inject({ method: 'POST', url: '/v1/sync/push', headers: A.h, payload: { tasks: [{ id: SHARED_ID, title: 'A sync', updatedAt: 1000, createdAt: 1000 }] } });
  const pb = await app.inject({ method: 'POST', url: '/v1/sync/push', headers: B.h, payload: { tasks: [{ id: SHARED_ID, title: 'B sync', updatedAt: 1000, createdAt: 1000 }] } });
  assert.equal(pa.json().results[0].applied, true);
  assert.equal(pb.json().results[0].applied, true, 'same id + same updated_at must still apply for a different user');

  const la = await app.inject({ method: 'POST', url: '/v1/sync/pull', headers: A.h, payload: { since: 0 } });
  const lb = await app.inject({ method: 'POST', url: '/v1/sync/pull', headers: B.h, payload: { since: 0 } });
  assert.deepEqual(la.json().tasks.map(t => t.title), ['A sync']);
  assert.deepEqual(lb.json().tasks.map(t => t.title), ['B sync']);
  await app.close();
});

test('legacy global-id schema migrates to (user_id,id) without losing rows', async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'yadkar-mig-'));
  const file = path.join(dir, 'legacy.db');

  // build an "old" database by hand: tasks keyed by id alone
  const old = new DatabaseSync(file);
  old.exec(`
    CREATE TABLE users (id TEXT PRIMARY KEY, email TEXT UNIQUE, created_at INTEGER NOT NULL);
    CREATE TABLE devices (id TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id), name TEXT, created_at INTEGER NOT NULL, last_seen_at INTEGER NOT NULL);
    CREATE TABLE task_lists (id TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id), name TEXT NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER);
    CREATE TABLE tasks (
      id TEXT PRIMARY KEY,
      user_id TEXT NOT NULL REFERENCES users(id),
      list_id TEXT REFERENCES task_lists(id),
      title TEXT NOT NULL,
      notes TEXT NOT NULL DEFAULT '',
      due_millis INTEGER, has_time INTEGER NOT NULL DEFAULT 0,
      priority TEXT NOT NULL DEFAULT 'NONE', project TEXT NOT NULL DEFAULT 'Inbox',
      tags TEXT NOT NULL DEFAULT '[]', remind_millis INTEGER,
      done INTEGER NOT NULL DEFAULT 0, done_at INTEGER,
      pinned INTEGER NOT NULL DEFAULT 0, archived INTEGER NOT NULL DEFAULT 0,
      deleted_at INTEGER, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL,
      repeat_rule TEXT, sort_order INTEGER NOT NULL DEFAULT 0
    );
  `);
  old.prepare('INSERT INTO users (id,email,created_at) VALUES (?,?,?)').run('u1', null, 1);
  old.prepare('INSERT INTO users (id,email,created_at) VALUES (?,?,?)').run('u2', null, 1);
  old.prepare('INSERT INTO tasks (id,user_id,title,notes,tags,created_at,updated_at) VALUES (?,?,?,?,?,?,?)')
    .run('legacy-1', 'u1', 'Old A', 'note', '["x"]', 100, 200);
  old.prepare('INSERT INTO tasks (id,user_id,title,created_at,updated_at) VALUES (?,?,?,?,?)')
    .run('legacy-2', 'u2', 'Old B', 100, 300);
  old.close();

  const db = openDb(file); // runs the migration
  const sql = db.prepare("SELECT sql FROM sqlite_master WHERE type='table' AND name='tasks'").get().sql;
  assert.match(sql, /PRIMARY KEY\s*\(\s*user_id\s*,\s*id\s*\)/i);

  const rows = db.prepare('SELECT * FROM tasks ORDER BY id').all();
  assert.equal(rows.length, 2);
  assert.equal(rows[0].id, 'legacy-1');
  assert.equal(rows[0].user_id, 'u1');
  assert.equal(rows[0].title, 'Old A');
  assert.equal(rows[0].notes, 'note');
  assert.equal(rows[0].tags, '["x"]');
  assert.equal(rows[0].updated_at, 200);
  assert.equal(rows[1].id, 'legacy-2');
  assert.equal(rows[1].user_id, 'u2');

  // and the migrated db accepts a colliding id for another user
  const ins = db.prepare('INSERT INTO tasks (id,user_id,title,created_at,updated_at) VALUES (?,?,?,?,?)');
  ins.run('legacy-1', 'u2', 'New for B', 400, 400);
  assert.equal(db.prepare('SELECT COUNT(*) c FROM tasks WHERE id=?').get('legacy-1').c, 2);

  // re-opening is a no-op, not a second rebuild
  db.close();
  const again = openDb(file);
  assert.equal(again.prepare('SELECT COUNT(*) c FROM tasks').get().c, 3);
  again.close();
});
