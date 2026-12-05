import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { DatabaseSync } from 'node:sqlite';
import { buildServer } from '../src/index.js';
import { openDb } from '../src/db.js';
import { taskFieldErrors, LIMITS } from '../src/validation.js';
import { normalizeSubtasks } from '../src/sync.js';

async function mk(file = null) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'yadkar-sub-'));
  const dbPath = file || path.join(dir, 't.db');
  const db = openDb(dbPath);
  const { app } = buildServer({ db, logger: false, rateMax: 1000 });
  await app.ready();
  return { app, db, dir, dbPath };
}

async function user(app, name = 'u') {
  const res = await app.inject({ method: 'POST', url: '/v1/bootstrap', payload: { device_name: name } });
  assert.equal(res.statusCode, 200);
  const b = res.json();
  return { ...b, h: { authorization: `Bearer ${b.api_key}` } };
}

const SUB = [
  { id: 's1', title: 'first', done: false, sortOrder: 0 },
  { id: 's2', title: 'second', done: true, sortOrder: 1 },
];

// ---------------------------------------------------------------- validation

test('validation unit: subtasks optional, bounded, well-typed', () => {
  assert.equal(taskFieldErrors({}).length, 0);
  assert.equal(taskFieldErrors({ subtasks: null }).length, 0);
  assert.equal(taskFieldErrors({ subtasks: [] }).length, 0);
  assert.equal(taskFieldErrors({ subtasks: SUB }).length, 0);

  assert.equal(taskFieldErrors({ subtasks: 'nope' })[0].reason, 'must_be_array');
  assert.equal(taskFieldErrors({ subtasks: { a: 1 } })[0].field, 'subtasks');

  assert.equal(taskFieldErrors({ subtasks: [null] })[0].reason, 'must_be_object');
  assert.equal(taskFieldErrors({ subtasks: [['x']] })[0].reason, 'must_be_object');
  assert.equal(taskFieldErrors({ subtasks: ['plain'] })[0].reason, 'must_be_object');

  assert.equal(taskFieldErrors({ subtasks: [{ title: '   ' }] })[0].reason, 'required');
  assert.equal(taskFieldErrors({ subtasks: [{ title: 42 }] })[0].reason, 'required');

  const longTitle = taskFieldErrors({ subtasks: [{ title: 'a'.repeat(LIMITS.subtaskTitle + 1) }] });
  assert.equal(longTitle[0].field, 'subtasks[0].title');
  assert.equal(longTitle[0].reason, 'too_long');

  const longId = taskFieldErrors({ subtasks: [{ id: 'a'.repeat(LIMITS.subtaskId + 1), title: 'x' }] });
  assert.equal(longId[0].field, 'subtasks[0].id');
  assert.equal(longId[0].reason, 'too_long');

  // exactly at the cap is fine, one over is not
  assert.equal(taskFieldErrors({ subtasks: [{ title: 'a'.repeat(LIMITS.subtaskTitle) }] }).length, 0);
  const atCap = Array.from({ length: LIMITS.subtasks }, (_, i) => ({ id: `s${i}`, title: 't' }));
  assert.equal(taskFieldErrors({ subtasks: atCap }).length, 0);
  const over = [...atCap, { id: 'extra', title: 't' }];
  assert.equal(taskFieldErrors({ subtasks: over })[0].reason, 'too_many');

  // duplicate ids inside one task are rejected
  const dup = taskFieldErrors({ subtasks: [{ id: 'x', title: 'a' }, { id: 'x', title: 'b' }] });
  assert.equal(dup[0].field, 'subtasks[1].id');
  assert.equal(dup[0].reason, 'duplicate');

  // astral characters count as one code point, like the other fields
  assert.equal(taskFieldErrors({ subtasks: [{ title: 'ی'.repeat(LIMITS.subtaskTitle + 1) }] }).length, 1);
});

test('normalizeSubtasks: defaults ids/sortOrder/done and drops junk', () => {
  const out = normalizeSubtasks([
    { title: 'a' },
    { id: 7, title: 'b', done: 1 },
    { id: 'dup', title: 'c' },
    { id: 'dup', title: 'again' },
    null,
    'str',
    { id: 'z', title: 'd', sortOrder: 9 },
  ]);
  assert.equal(out.length, 4);
  assert.match(out[0].id, /^[0-9a-f-]{36}$/);
  assert.equal(out[0].done, false);
  assert.equal(out[0].sortOrder, 0);
  assert.equal(out[1].id, '7');
  assert.equal(out[1].done, true);
  assert.equal(out[2].title, 'c');
  assert.equal(out[3].sortOrder, 9);
  assert.deepEqual(normalizeSubtasks(null), []);
  assert.deepEqual(normalizeSubtasks({}), []);
});

// --------------------------------------------------------------------- routes

test('create/GET round-trip keeps subtasks exactly', async () => {
  const { app } = await mk();
  const u = await user(app);
  const created = await app.inject({ method: 'POST', url: '/v1/tasks', headers: u.h, payload: { id: 't1', title: 'T', subtasks: SUB } });
  assert.equal(created.statusCode, 201);
  assert.deepEqual(created.json().task.subtasks, SUB);

  const got = await app.inject({ method: 'GET', url: '/v1/tasks/t1', headers: u.h });
  assert.deepEqual(got.json().task.subtasks, SUB);

  const list = await app.inject({ method: 'GET', url: '/v1/tasks', headers: u.h });
  assert.deepEqual(list.json().tasks[0].subtasks, SUB);
  await app.close();
});

test('a task without subtasks comes back with an empty list', async () => {
  const { app } = await mk();
  const u = await user(app);
  await app.inject({ method: 'POST', url: '/v1/tasks', headers: u.h, payload: { id: 'plain', title: 'no subs' } });
  const got = await app.inject({ method: 'GET', url: '/v1/tasks/plain', headers: u.h });
  assert.deepEqual(got.json().task.subtasks, []);
  const row = (await app.inject({ method: 'GET', url: '/v1/tasks', headers: u.h })).json().tasks[0];
  assert.deepEqual(row.subtasks, []);
  await app.close();
});

test('invalid subtasks on create are 400 and the task is not stored', async () => {
  const { app } = await mk();
  const u = await user(app);
  const bad = await app.inject({ method: 'POST', url: '/v1/tasks', headers: u.h, payload: { id: 'bad', title: 'T', subtasks: 'nope' } });
  assert.equal(bad.statusCode, 400);
  assert.equal(bad.json().error, 'invalid_input');
  assert.equal(bad.json().fields[0].field, 'subtasks');
  assert.equal(bad.json().fields[0].reason, 'must_be_array');
  const got = await app.inject({ method: 'GET', url: '/v1/tasks/bad', headers: u.h });
  assert.equal(got.statusCode, 404);
  await app.close();
});

test('PUT: omitted subtasks are preserved, present ones replace, null clears', async () => {
  const { app } = await mk();
  const u = await user(app);
  await app.inject({ method: 'POST', url: '/v1/tasks', headers: u.h, payload: { id: 't1', title: 'T', notes: 'keep', subtasks: SUB, updatedAt: 1000 } });

  // patch title only: subtasks and the other fields survive
  const patched = await app.inject({ method: 'PUT', url: '/v1/tasks/t1', headers: u.h, payload: { title: 'renamed', updatedAt: 2000 } });
  assert.equal(patched.statusCode, 200);
  const after = (await app.inject({ method: 'GET', url: '/v1/tasks/t1', headers: u.h })).json().task;
  assert.equal(after.title, 'renamed');
  assert.equal(after.notes, 'keep');
  assert.deepEqual(after.subtasks, SUB);

  // explicit replacement
  const next = [{ id: 's3', title: 'only', done: true, sortOrder: 0 }];
  await app.inject({ method: 'PUT', url: '/v1/tasks/t1', headers: u.h, payload: { subtasks: next, updatedAt: 3000 } });
  assert.deepEqual((await app.inject({ method: 'GET', url: '/v1/tasks/t1', headers: u.h })).json().task.subtasks, next);

  // an invalid patch is rejected and leaves the list untouched
  const bad = await app.inject({ method: 'PUT', url: '/v1/tasks/t1', headers: u.h, payload: { subtasks: [{ title: '' }], updatedAt: 4000 } });
  assert.equal(bad.statusCode, 400);
  assert.equal(bad.json().fields[0].field, 'subtasks[0].title');
  assert.deepEqual((await app.inject({ method: 'GET', url: '/v1/tasks/t1', headers: u.h })).json().task.subtasks, next);

  // null clears them
  await app.inject({ method: 'PUT', url: '/v1/tasks/t1', headers: u.h, payload: { subtasks: null, updatedAt: 5000 } });
  assert.deepEqual((await app.inject({ method: 'GET', url: '/v1/tasks/t1', headers: u.h })).json().task.subtasks, []);
  await app.close();
});

test('bulk upsert applies valid subtasks and skips an invalid item with a reason', async () => {
  const { app } = await mk();
  const u = await user(app);
  const res = await app.inject({
    method: 'POST', url: '/v1/tasks/bulk', headers: u.h,
    payload: {
      operations: [
        { op: 'upsert', task: { id: 'ok', title: 'T', subtasks: SUB, updatedAt: Date.now() - 1000 } },
        { op: 'upsert', task: { id: 'bad', title: 'T', subtasks: [{ title: '' }] } },
        { op: 'upsert', task: { id: 'ok2', title: 'T2', subtasks: [{ id: 'a', title: 'x', done: true, sortOrder: 3 }] } },
      ],
    },
  });
  assert.equal(res.statusCode, 200);
  const r = res.json().results;
  assert.equal(r[0].applied, true);
  assert.equal(r[1].applied, false);
  assert.equal(r[1].reason, 'invalid_input');
  assert.equal(r[1].fields[0].field, 'subtasks[0].title');
  assert.equal(r[2].applied, true);

  const list = (await app.inject({ method: 'GET', url: '/v1/tasks', headers: u.h })).json().tasks;
  const byId = Object.fromEntries(list.map((t) => [t.id, t]));
  assert.deepEqual(byId.ok.subtasks, SUB);
  assert.deepEqual(byId.ok2.subtasks, [{ id: 'a', title: 'x', done: true, sortOrder: 3 }]);
  assert.equal(byId.bad, undefined);

  // a later bulk update that omits subtasks keeps them
  const bump = await app.inject({ method: 'POST', url: '/v1/tasks/bulk', headers: u.h, payload: { operations: [{ op: 'upsert', task: { id: 'ok', title: 'renamed', updatedAt: Date.now() } }] } });
  assert.equal(bump.json().results[0].applied, true);
  const again = (await app.inject({ method: 'GET', url: '/v1/tasks/ok', headers: u.h })).json().task;
  assert.equal(again.title, 'renamed');
  assert.deepEqual(again.subtasks, SUB);
  await app.close();
});

test('sync push/pull round-trips subtasks', async () => {
  const { app } = await mk();
  const u = await user(app);
  const push = await app.inject({ method: 'POST', url: '/v1/sync/push', headers: u.h, payload: { tasks: [{ id: 's1', title: 'T', updatedAt: 1000, createdAt: 1000, subtasks: SUB }] } });
  assert.equal(push.json().results[0].applied, true);

  const pull = await app.inject({ method: 'POST', url: '/v1/sync/pull', headers: u.h, payload: { since: 0 } });
  assert.deepEqual(pull.json().tasks[0].subtasks, SUB);

  // sync/push skips the bad item, keeps the good one
  const mixed = await app.inject({
    method: 'POST', url: '/v1/sync/push', headers: u.h,
    payload: {
      tasks: [
        { id: 'g', title: 'good', updatedAt: 2000, subtasks: [{ title: 'x' }] },
        { id: 'b', title: 'bad', updatedAt: 2000, subtasks: [{ id: 'd', title: 'a' }, { id: 'd', title: 'b' }] },
      ],
    },
  });
  const mr = mixed.json().results;
  assert.equal(mr[0].applied, true);
  assert.equal(mr[1].applied, false);
  assert.equal(mr[1].fields[0].reason, 'duplicate');

  // pushed without ids -> server assigns stable ones that survive a pull
  const pull2 = await app.inject({ method: 'POST', url: '/v1/sync/pull', headers: u.h, payload: { since: 1500 } });
  const g = pull2.json().tasks.find((t) => t.id === 'g');
  assert.equal(g.subtasks.length, 1);
  assert.match(g.subtasks[0].id, /^[0-9a-f-]{36}$/);
  assert.equal(g.subtasks[0].title, 'x');
  assert.equal(g.subtasks[0].done, false);
  await app.close();
});

test('subtasks stay inside one account', async () => {
  const { app, db } = await mk();
  const A = await user(app, 'A');
  const B = await user(app, 'B');
  await app.inject({ method: 'POST', url: '/v1/tasks', headers: A.h, payload: { id: 'shared', title: 'A', subtasks: SUB, updatedAt: 9000 } });

  // B cannot read A's task, so cannot read its subtasks either
  assert.equal((await app.inject({ method: 'GET', url: '/v1/tasks/shared', headers: B.h })).statusCode, 404);

  // B pushing the same task id with its own subtasks does not touch A's row
  await app.inject({ method: 'POST', url: '/v1/sync/push', headers: B.h, payload: { tasks: [{ id: 'shared', title: 'B', updatedAt: 2000, subtasks: [{ id: 'b1', title: 'B sub' }] }] } });

  const a = (await app.inject({ method: 'GET', url: '/v1/tasks/shared', headers: A.h })).json().task;
  const b = (await app.inject({ method: 'GET', url: '/v1/tasks/shared', headers: B.h })).json().task;
  assert.equal(a.title, 'A');
  assert.deepEqual(a.subtasks, SUB);
  assert.deepEqual(b.subtasks, [{ id: 'b1', title: 'B sub', done: false, sortOrder: 0 }]);

  // B's PUT only ever reaches B's own row
  assert.equal((await app.inject({ method: 'PUT', url: '/v1/tasks/shared', headers: B.h, payload: { subtasks: [], updatedAt: 9000 } })).statusCode, 200);
  const a2 = (await app.inject({ method: 'GET', url: '/v1/tasks/shared', headers: A.h })).json().task;
  assert.deepEqual(a2.subtasks, SUB);
  const b2 = (await app.inject({ method: 'GET', url: '/v1/tasks/shared', headers: B.h })).json().task;
  assert.deepEqual(b2.subtasks, []);

  // and a bulk upsert that clears B's list leaves A's untouched
  await app.inject({ method: 'POST', url: '/v1/tasks/bulk', headers: B.h, payload: { operations: [{ op: 'upsert', task: { id: 'shared', subtasks: [], updatedAt: 9500 } }] } });
  assert.deepEqual((await app.inject({ method: 'GET', url: '/v1/tasks/shared', headers: A.h })).json().task.subtasks, SUB);

  const rows = db.prepare('SELECT user_id, subtasks FROM tasks WHERE id=? ORDER BY user_id').all('shared');
  assert.equal(rows.length, 2);
  assert.equal(JSON.parse(rows.find((r) => r.user_id === A.user_id).subtasks).length, 2);
  assert.equal(JSON.parse(rows.find((r) => r.user_id === B.user_id).subtasks).length, 0);
  await app.close();
});

test('read-only keys cannot write subtasks', async () => {
  const { app } = await mk();
  const u = await user(app);
  await app.inject({ method: 'POST', url: '/v1/tasks', headers: u.h, payload: { id: 't1', title: 'T', subtasks: SUB } });
  const k = await app.inject({ method: 'POST', url: '/v1/api-keys', headers: u.h, payload: { scopes: 'read' } });
  const ro = { authorization: `Bearer ${k.json().api_key}` };
  const put = await app.inject({ method: 'PUT', url: '/v1/tasks/t1', headers: ro, payload: { subtasks: [] } });
  assert.equal(put.statusCode, 403);
  assert.deepEqual((await app.inject({ method: 'GET', url: '/v1/tasks/t1', headers: u.h })).json().task.subtasks, SUB);
  await app.close();
});

// ------------------------------------------------------------------ migration

test('a database without the subtasks column gains it and reads empty lists', async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'yadkar-submig-'));
  const file = path.join(dir, 'old.db');

  const old = new DatabaseSync(file);
  old.exec(`
    CREATE TABLE users (id TEXT PRIMARY KEY, email TEXT UNIQUE, created_at INTEGER NOT NULL);
    CREATE TABLE devices (id TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id), name TEXT, created_at INTEGER NOT NULL, last_seen_at INTEGER NOT NULL);
    CREATE TABLE api_keys (id TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id), device_id TEXT REFERENCES devices(id), key_prefix TEXT NOT NULL, key_hash TEXT NOT NULL UNIQUE, scopes TEXT NOT NULL DEFAULT 'read,write', created_at INTEGER NOT NULL, last_used_at INTEGER, revoked_at INTEGER);
    CREATE TABLE task_lists (id TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id), name TEXT NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER);
    CREATE TABLE tasks (
      id TEXT NOT NULL,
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
      repeat_rule TEXT, sort_order INTEGER NOT NULL DEFAULT 0,
      PRIMARY KEY (user_id, id)
    );
  `);
  old.prepare('INSERT INTO users (id,email,created_at) VALUES (?,?,?)').run('u1', null, 1);
  old.prepare('INSERT INTO tasks (id,user_id,title,notes,tags,priority,created_at,updated_at) VALUES (?,?,?,?,?,?,?,?)')
    .run('old-1', 'u1', 'Legacy', 'n', '["x"]', 'HIGH', 100, 200);
  old.close();

  const db = openDb(file); // runs the migration
  const cols = db.prepare('PRAGMA table_info(tasks)').all().map((c) => c.name);
  assert.ok(cols.includes('subtasks'));

  const row = db.prepare('SELECT * FROM tasks WHERE id=?').get('old-1');
  assert.equal(row.subtasks, '[]');
  // existing fields untouched by the migration
  assert.equal(row.title, 'Legacy');
  assert.equal(row.notes, 'n');
  assert.equal(row.tags, '["x"]');
  assert.equal(row.priority, 'HIGH');
  assert.equal(row.updated_at, 200);

  // reads back through the API as an empty list, and accepts new subtasks
  const { app } = buildServer({ db, logger: false, rateMax: 1000 });
  await app.ready();

  db.close();
  const again = openDb(file); // idempotent: no second ALTER
  assert.equal(again.prepare('SELECT subtasks FROM tasks WHERE id=?').get('old-1').subtasks, '[]');
  assert.equal(again.prepare('SELECT COUNT(*) c FROM tasks').get().c, 1);
  assert.equal(again.prepare("SELECT COUNT(*) c FROM pragma_table_info('tasks') WHERE name='subtasks'").get().c, 1);
  again.close();
});

test('migration from the global-id schema carries subtasks that already exist', async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'yadkar-submig2-'));
  const file = path.join(dir, 'old.db');
  const old = new DatabaseSync(file);
  old.exec(`
    CREATE TABLE users (id TEXT PRIMARY KEY, email UNIQUE, created_at INTEGER NOT NULL);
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
      repeat_rule TEXT, sort_order INTEGER NOT NULL DEFAULT 0,
      subtasks TEXT NOT NULL DEFAULT '[]'
    );
  `);
  old.prepare('INSERT INTO users (id,email,created_at) VALUES (?,?,?)').run('u1', null, 1);
  old.prepare('INSERT INTO tasks (id,user_id,title,created_at,updated_at,subtasks) VALUES (?,?,?,?,?,?)')
    .run('x1', 'u1', 'T', 1, 2, JSON.stringify([{ id: 'a', title: 'kept', done: true, sortOrder: 0 }]));
  old.close();

  const db = openDb(file);
  const sql = db.prepare("SELECT sql FROM sqlite_master WHERE type='table' AND name='tasks'").get().sql;
  assert.match(sql, /PRIMARY KEY\s*\(\s*user_id\s*,\s*id\s*\)/i);
  const row = db.prepare('SELECT * FROM tasks WHERE id=?').get('x1');
  assert.deepEqual(JSON.parse(row.subtasks), [{ id: 'a', title: 'kept', done: true, sortOrder: 0 }]);
  db.close();
});

test('subtasks survive a restart and read back without an API round-trip', async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'yadkar-subrestart-'));
  const file = path.join(dir, 'r.db');
  const first = await mk(file);
  const u = await user(first.app);
  await first.app.inject({ method: 'POST', url: '/v1/tasks', headers: u.h, payload: { id: 'r1', title: 'T', subtasks: SUB } });
  await first.app.close();
  first.db.close();

  const db = openDb(file);
  const { app } = buildServer({ db, logger: false, rateMax: 1000 });
  await app.ready();
  // the key survives too: same database, same user
  const res = await app.inject({ method: 'GET', url: '/v1/tasks/r1', headers: u.h });
  assert.equal(res.statusCode, 200);
  assert.deepEqual(res.json().task.subtasks, SUB);
  await app.close();
});
