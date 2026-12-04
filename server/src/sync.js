/**
 * Sync logic: offline-first, last-write-wins by updated_at, tombstones via deleted_at.
 * Pure-ish functions for testability.
 */

import crypto from 'node:crypto';

export function normalizeTask(t, userId) {
  const now = Date.now();
  return {
    id: normalizeId(t.id),
    user_id: userId,
    list_id: t.list_id ?? null,
    title: String(t.title ?? ''),
    notes: String(t.notes ?? ''),
    due_millis: numOrNull(t.due_millis ?? t.dueMillis),
    has_time: boolInt(t.has_time ?? t.hasTime),
    priority: String(t.priority ?? 'NONE'),
    project: String(t.project ?? 'Inbox'),
    tags: JSON.stringify(Array.isArray(t.tags) ? t.tags : []),
    remind_millis: numOrNull(t.remind_millis ?? t.remindMillis),
    done: boolInt(t.done),
    done_at: numOrNull(t.done_at ?? t.doneAt),
    pinned: boolInt(t.pinned),
    archived: boolInt(t.archived),
    deleted_at: numOrNull(t.deleted_at ?? t.deletedAt),
    created_at: millisOr(t.created_at ?? t.createdAt, now),
    updated_at: millisOr(t.updated_at ?? t.updatedAt, now),
    repeat_rule: t.repeat_rule ?? t.repeatRule ?? null,
    sort_order: numOr(t.sort_order ?? t.sortOrder, 0),
  };
}

/**
 * A task arriving over sync/push without an id used to be stored under the
 * literal string "undefined", so every such task collapsed into one row.
 * Give it a fresh UUID instead.
 */
export function normalizeId(raw) {
  if (raw === undefined || raw === null) return crypto.randomUUID();
  const s = String(raw).trim();
  if (s === '' || s === 'undefined' || s === 'null') return crypto.randomUUID();
  return s;
}

/** Invalid or unparsable timestamps (NaN) fall back instead of poisoning LWW. */
function millisOr(v, fallback) {
  const n = Number(v);
  return Number.isFinite(n) ? n : fallback;
}

function numOr(v, fallback) {
  const n = Number(v);
  return Number.isFinite(n) ? n : fallback;
}

function numOrNull(v) { const n = v === null || v === undefined || v === '' ? null : Number(v); return n === null || Number.isFinite(n) ? n : null; }
function boolInt(v) { return v ? 1 : 0; }

export function lwwWins(incoming, existing) {
  if (!existing) return 'apply';
  if (Number(incoming.updated_at) > Number(existing.updated_at)) return 'apply';
  if (Number(incoming.updated_at) < Number(existing.updated_at)) return 'skip';
  // tie: deterministic - deleted wins (tombstone safety), else skip
  if (incoming.deleted_at && !existing.deleted_at) return 'apply';
  return 'skip';
}

export function applyTaskPush(db, userId, incomingRaw) {
  const incoming = normalizeTask(incomingRaw, userId);
  const existing = db.prepare('SELECT * FROM tasks WHERE id=? AND user_id=?').get(incoming.id, userId);
  const decision = lwwWins(incoming, existing);
  if (decision === 'skip') return { id: incoming.id, applied: false, reason: 'stale' };

  db.prepare(`
    INSERT INTO tasks (id,user_id,list_id,title,notes,due_millis,has_time,priority,project,tags,remind_millis,done,done_at,pinned,archived,deleted_at,created_at,updated_at,repeat_rule,sort_order)
    VALUES (@id,@user_id,@list_id,@title,@notes,@due_millis,@has_time,@priority,@project,@tags,@remind_millis,@done,@done_at,@pinned,@archived,@deleted_at,@created_at,@updated_at,@repeat_rule,@sort_order)
    ON CONFLICT(user_id,id) DO UPDATE SET
      list_id=excluded.list_id,title=excluded.title,notes=excluded.notes,due_millis=excluded.due_millis,has_time=excluded.has_time,
      priority=excluded.priority,project=excluded.project,tags=excluded.tags,remind_millis=excluded.remind_millis,done=excluded.done,
      done_at=excluded.done_at,pinned=excluded.pinned,archived=excluded.archived,deleted_at=excluded.deleted_at,
      updated_at=excluded.updated_at,repeat_rule=excluded.repeat_rule,sort_order=excluded.sort_order
  `).run(incoming);

  db.prepare('INSERT INTO sync_log (user_id,device_id,entity,entity_id,action,at) VALUES (?,?,?,?,?,?)')
    .run(userId, incomingRaw.device_id ?? null, 'task', incoming.id, incoming.deleted_at ? 'delete' : 'upsert', Date.now());
  return { id: incoming.id, applied: true };
}

export function pullTasks(db, userId, since = 0, limit = 500) {
  const rows = db.prepare(
    'SELECT * FROM tasks WHERE user_id=? AND updated_at > ? ORDER BY updated_at ASC LIMIT ?'
  ).all(userId, Number(since) || 0, Math.min(Number(limit) || 500, 1000));
  return rows.map(rowToTask);
}

export function rowToTask(r) {
  return {
    id: r.id,
    list_id: r.list_id,
    title: r.title,
    notes: r.notes,
    dueMillis: r.due_millis,
    hasTime: !!r.has_time,
    priority: r.priority,
    project: r.project,
    tags: safeJsonArray(r.tags),
    remindMillis: r.remind_millis,
    done: !!r.done,
    doneAt: r.done_at,
    pinned: !!r.pinned,
    archived: !!r.archived,
    deletedAt: r.deleted_at,
    createdAt: r.created_at,
    updatedAt: r.updated_at,
    repeatRule: r.repeat_rule,
    sortOrder: r.sort_order,
  };
}

function safeJsonArray(s) { try { const v = JSON.parse(s || '[]'); return Array.isArray(v) ? v : []; } catch { return []; } }
