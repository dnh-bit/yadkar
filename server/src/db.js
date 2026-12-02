import { DatabaseSync } from 'node:sqlite';
import fs from 'node:fs';
import path from 'node:path';

function wrapStmt(stmt) {
  return {
    run(...args) {
      const a = normalizeArgs(args);
      const r = a === undefined ? stmt.run() : stmt.run(a);
      return { changes: Number(r?.changes ?? 0), lastInsertRowid: r?.lastInsertRowid };
    },
    get(...args) {
      const a = normalizeArgs(args);
      return a === undefined ? stmt.get() : stmt.get(a);
    },
    all(...args) {
      const a = normalizeArgs(args);
      return a === undefined ? stmt.all() : stmt.all(a);
    },
  };
}

function normalizeArgs(args) {
  if (args.length === 0) return undefined;
  if (args.length === 1) {
    const a = args[0];
    if (a && typeof a === 'object' && !Array.isArray(a)) return a; // named params
    return [a];
  }
  return args; // positional
}

function wrapDb(db) {
  return {
    exec(sql) { db.exec(sql); },
    pragma(p) { try { return db.prepare(`PRAGMA ${p}`).all(); } catch { return []; } },
    prepare(sql) { return wrapStmt(db.prepare(sql)); },
    transaction(fn) {
      return (...args) => {
        db.exec('BEGIN');
        try {
          const res = fn(...args);
          db.exec('COMMIT');
          return res;
        } catch (e) {
          try { db.exec('ROLLBACK'); } catch {}
          throw e;
        }
      };
    },
    close() { db.close(); },
    _raw: db,
  };
}

export function openDb(dbPath) {
  fs.mkdirSync(path.dirname(dbPath), { recursive: true });
  const raw = new DatabaseSync(dbPath);
  const db = wrapDb(raw);
  db.pragma('journal_mode = WAL');
  db.pragma('synchronous = NORMAL');
  db.pragma('foreign_keys = ON');
  migrate(db);
  return db;
}

function migrate(db) {
  db.exec(`
    CREATE TABLE IF NOT EXISTS users (
      id TEXT PRIMARY KEY,
      email TEXT UNIQUE,
      created_at INTEGER NOT NULL
    );
    CREATE TABLE IF NOT EXISTS devices (
      id TEXT PRIMARY KEY,
      user_id TEXT NOT NULL REFERENCES users(id),
      name TEXT,
      created_at INTEGER NOT NULL,
      last_seen_at INTEGER NOT NULL
    );
    CREATE TABLE IF NOT EXISTS api_keys (
      id TEXT PRIMARY KEY,
      user_id TEXT NOT NULL REFERENCES users(id),
      device_id TEXT REFERENCES devices(id),
      key_prefix TEXT NOT NULL,
      key_hash TEXT NOT NULL UNIQUE,
      scopes TEXT NOT NULL DEFAULT 'read,write',
      created_at INTEGER NOT NULL,
      last_used_at INTEGER,
      revoked_at INTEGER
    );
    CREATE TABLE IF NOT EXISTS task_lists (
      id TEXT PRIMARY KEY,
      user_id TEXT NOT NULL REFERENCES users(id),
      name TEXT NOT NULL,
      updated_at INTEGER NOT NULL,
      deleted_at INTEGER
    );
    CREATE TABLE IF NOT EXISTS tasks (
      id TEXT PRIMARY KEY,
      user_id TEXT NOT NULL REFERENCES users(id),
      list_id TEXT REFERENCES task_lists(id),
      title TEXT NOT NULL,
      notes TEXT NOT NULL DEFAULT '',
      due_millis INTEGER,
      has_time INTEGER NOT NULL DEFAULT 0,
      priority TEXT NOT NULL DEFAULT 'NONE',
      project TEXT NOT NULL DEFAULT 'Inbox',
      tags TEXT NOT NULL DEFAULT '[]',
      remind_millis INTEGER,
      done INTEGER NOT NULL DEFAULT 0,
      done_at INTEGER,
      pinned INTEGER NOT NULL DEFAULT 0,
      archived INTEGER NOT NULL DEFAULT 0,
      deleted_at INTEGER,
      created_at INTEGER NOT NULL,
      updated_at INTEGER NOT NULL,
      repeat_rule TEXT,
      sort_order INTEGER NOT NULL DEFAULT 0
    );
    CREATE INDEX IF NOT EXISTS idx_tasks_user_updated ON tasks(user_id, updated_at);
    CREATE INDEX IF NOT EXISTS idx_tasks_user_deleted ON tasks(user_id, deleted_at);
    CREATE TABLE IF NOT EXISTS sync_log (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      user_id TEXT NOT NULL,
      device_id TEXT,
      entity TEXT NOT NULL,
      entity_id TEXT NOT NULL,
      action TEXT NOT NULL,
      at INTEGER NOT NULL
    );
  `);
}
