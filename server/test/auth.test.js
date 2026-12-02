import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { openDb } from '../src/db.js';
import { createApiKey, resolveApiKey, hashKey } from '../src/auth.js';

function mkdb() {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'yadkar-db-'));
  const db = openDb(path.join(dir, 't.db'));
  db.prepare('INSERT INTO users (id,email,created_at) VALUES (?,?,?)').run('u1', null, Date.now());
  return db;
}

test('api key create/resolve/hash', () => {
  const db = mkdb();
  const k = createApiKey(db, { userId: 'u1', scopes: 'read,write' });
  assert.ok(k.raw.startsWith('yk_'));
  assert.equal(k.hash, undefined); // raw object shouldn't expose hash
  const row = resolveApiKey(db, k.raw);
  assert.equal(row.user_id, 'u1');
  assert.equal(resolveApiKey(db, 'yk_bad'), null);
});

test('revoked key does not resolve', () => {
  const db = mkdb();
  const k = createApiKey(db, { userId: 'u1' });
  db.prepare('UPDATE api_keys SET revoked_at=? WHERE id=?').run(Date.now(), k.id);
  assert.equal(resolveApiKey(db, k.raw), null);
});

test('hash is stable sha256 hex', () => {
  const h = hashKey('abc');
  assert.equal(h.length, 64);
  assert.equal(h, hashKey('abc'));
});
