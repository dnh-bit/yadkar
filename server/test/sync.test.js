import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { openDb } from '../src/db.js';
import { applyTaskPush, pullTasks, lwwWins } from '../src/sync.js';
import { createApiKey, resolveApiKey, hashKey } from '../src/auth.js';

function mkdb() {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'yadkar-db-'));
  const db = openDb(path.join(dir, 't.db'));
  const now = Date.now();
  db.prepare('INSERT INTO users (id,email,created_at) VALUES (?,?,?)').run('u1', null, now);
  return db;
}

test('lww: newer updated_at wins', () => {
  assert.equal(lwwWins({ updated_at: 200 }, { updated_at: 100 }), 'apply');
  assert.equal(lwwWins({ updated_at: 100 }, { updated_at: 200 }), 'skip');
});

test('lww: tombstone wins on tie', () => {
  assert.equal(lwwWins({ updated_at: 100, deleted_at: 100 }, { updated_at: 100, deleted_at: null }), 'apply');
  assert.equal(lwwWins({ updated_at: 100, deleted_at: null }, { updated_at: 100, deleted_at: 100 }), 'skip');
});

test('push then pull returns task', () => {
  const db = mkdb();
  const r = applyTaskPush(db, 'u1', { id: 't1', title: 'A', updatedAt: 100, createdAt: 100, tags: ['x'] });
  assert.equal(r.applied, true);
  const rows = pullTasks(db, 'u1', 0);
  assert.equal(rows.length, 1);
  assert.equal(rows[0].title, 'A');
  assert.deepEqual(rows[0].tags, ['x']);
});

test('stale push is skipped', () => {
  const db = mkdb();
  applyTaskPush(db, 'u1', { id: 't1', title: 'New', updatedAt: 200, createdAt: 100 });
  const r = applyTaskPush(db, 'u1', { id: 't1', title: 'Old', updatedAt: 100, createdAt: 100 });
  assert.equal(r.applied, false);
  assert.equal(pullTasks(db, 'u1', 0)[0].title, 'New');
});

test('delete is tombstone and syncs', () => {
  const db = mkdb();
  applyTaskPush(db, 'u1', { id: 't1', title: 'A', updatedAt: 100, createdAt: 100 });
  applyTaskPush(db, 'u1', { id: 't1', title: 'A', updatedAt: 200, createdAt: 100, deletedAt: 200 });
  const rows = pullTasks(db, 'u1', 0);
  assert.equal(rows.length, 1);
  assert.ok(rows[0].deletedAt);
});

test('pull since filters by updated_at', () => {
  const db = mkdb();
  applyTaskPush(db, 'u1', { id: 't1', title: 'A', updatedAt: 100, createdAt: 100 });
  applyTaskPush(db, 'u1', { id: 't2', title: 'B', updatedAt: 200, createdAt: 100 });
  const rows = pullTasks(db, 'u1', 150);
  assert.equal(rows.length, 1);
  assert.equal(rows[0].id, 't2');
});
