import { DatabaseSync } from 'node:sqlite';
import fs from 'node:fs';
import path from 'node:path';

function wrapStmt(stmt) {
  return {
    run(...args) {
      const r = stmt.run(...spreadArgs(args));
      return { changes: Number(r?.changes ?? 0), lastInsertRowid: r?.lastInsertRowid };
    },
    get(...args) { return stmt.get(...spreadArgs(args)); },
    all(...args) { return stmt.all(...spreadArgs(args)); },
  };
}

function spreadArgs(args) {
  if (args.length === 0) return [];
  if (args.length === 1) {
    const a = args[0];
    // named params object (but not array/buffer)
    if (a && typeof a === 'object' && !Array.isArray(a) && !ArrayBuffer.isView(a)) return [a];
    return [a];
  }
  return args;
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
      id TEXT NOT NULL,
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
      sort_order INTEGER NOT NULL DEFAULT 0,
      subtasks TEXT NOT NULL DEFAULT '[]',
      PRIMARY KEY (user_id, id)
    );
    CREATE INDEX IF NOT EXISTS idx_tasks_user_updated ON tasks(user_id, updated_at);
    CREATE INDEX IF NOT EXISTS idx_tasks_user_deleted ON tasks(user_id, deleted_at);
    CREATE TABLE IF NOT EXISTS tag_colors (
      user_id TEXT NOT NULL REFERENCES users(id),
      tag TEXT NOT NULL,
      color TEXT,
      updated_at INTEGER NOT NULL,
      PRIMARY KEY (user_id, tag)
    );
    CREATE INDEX IF NOT EXISTS idx_tag_colors_user_updated ON tag_colors(user_id, updated_at);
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
  migrateTasksToUserScopedKey(db);
  addSubtaskColumn(db);
}

/**
 * Subtasks arrived after the table did, so a database created by an older
 * server has no `subtasks` column. Add it in place with a default of '[]':
 * every existing row reads back an empty list, nothing is rewritten, and
 * running this again (or on a fresh database, where CREATE TABLE already has
 * the column) is a no-op.
 */
function addSubtaskColumn(db) {
  const cols = db.prepare('PRAGMA table_info(tasks)').all();
  if (cols.some((c) => c.name === 'subtasks')) return;
  db.exec("BEGIN; ALTER TABLE tasks ADD COLUMN subtasks TEXT NOT NULL DEFAULT '[]'; COMMIT;");
}

/**
 * Older databases keyed tasks by `id` alone, so a task id was global: user B
 * pushing the same id as user A silently overwrote/absorbed A's row and got a
 * null task back. Rebuild the table with PRIMARY KEY (user_id, id) so a task id
 * is only unique inside one user's account. Existing rows keep their user_id.
 */
function migrateTasksToUserScopedKey(db) {
  const info = db.prepare("SELECT sql FROM sqlite_master WHERE type='table' AND name='tasks'").get();
  if (!info?.sql) return;
  const alreadyScoped = /PRIMARY\s+KEY\s*\(\s*user_id\s*,\s*id\s*\)/i.test(info.sql);
  if (alreadyScoped) return;

  // The rebuild happens before the subtasks column is added, so a database
  // that never had subtasks is handled by the later ALTER. If one somehow
  // does, carry the values across instead of dropping them.
  const hasSubtasks = db.prepare('PRAGMA table_info(tasks)').all().some((c) => c.name === 'subtasks');
  const subtasksCol = hasSubtasks ? 'subtasks' : "'[]'";

  db.exec(`
    BEGIN;
    CREATE TABLE tasks_migrated (
      id TEXT NOT NULL,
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
      sort_order INTEGER NOT NULL DEFAULT 0,
      subtasks TEXT NOT NULL DEFAULT '[]',
      PRIMARY KEY (user_id, id)
    );
    INSERT INTO tasks_migrated (id,user_id,list_id,title,notes,due_millis,has_time,priority,project,tags,remind_millis,done,done_at,pinned,archived,deleted_at,created_at,updated_at,repeat_rule,sort_order,subtasks)
      SELECT id,user_id,list_id,title,notes,due_millis,has_time,priority,project,tags,remind_millis,done,done_at,pinned,archived,deleted_at,created_at,updated_at,repeat_rule,sort_order,${subtasksCol} FROM tasks;
    DROP TABLE tasks;
    ALTER TABLE tasks_migrated RENAME TO tasks;
    CREATE INDEX IF NOT EXISTS idx_tasks_user_updated ON tasks(user_id, updated_at);
    CREATE INDEX IF NOT EXISTS idx_tasks_user_deleted ON tasks(user_id, deleted_at);
    COMMIT;
  `);
}
