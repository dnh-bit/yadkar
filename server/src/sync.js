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
    subtasks: JSON.stringify(normalizeSubtasks(t.subtasks)),
  };
}

/**
 * Subtasks as stored: a JSON array of {id,title,done,sortOrder}, in the given
 * order. Anything that is not an array (absent on an older client, null, a
 * stray object) becomes an empty list rather than an error, so existing data
 * keeps syncing untouched. Ids are kept as strings; a subtask without one gets
 * a fresh UUID so a later edit can address it, and repeated ids inside one task
 * are dropped (the first wins) so the list is always addressable.
 */
export function normalizeSubtasks(raw) {
  if (!Array.isArray(raw)) return [];
  const out = [];
  const seen = new Set();
  for (let i = 0; i < raw.length; i++) {
    const s = raw[i];
    if (!s || typeof s !== 'object' || Array.isArray(s)) continue;
    const title = String(s.title ?? '');
    let id = s.id === undefined || s.id === null || String(s.id).trim() === '' ? crypto.randomUUID() : String(s.id);
    if (seen.has(id)) continue;
    seen.add(id);
    const sortOrder = Number(s.sortOrder ?? s.sort_order ?? s.sort);
    out.push({
      id,
      title,
      done: s.done === true || s.done === 1 || s.done === 'true',
      sortOrder: Number.isFinite(sortOrder) ? Math.trunc(sortOrder) : i,
    });
  }
  return out;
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
    INSERT INTO tasks (id,user_id,list_id,title,notes,due_millis,has_time,priority,project,tags,remind_millis,done,done_at,pinned,archived,deleted_at,created_at,updated_at,repeat_rule,sort_order,subtasks)
    VALUES (@id,@user_id,@list_id,@title,@notes,@due_millis,@has_time,@priority,@project,@tags,@remind_millis,@done,@done_at,@pinned,@archived,@deleted_at,@created_at,@updated_at,@repeat_rule,@sort_order,@subtasks)
    ON CONFLICT(user_id,id) DO UPDATE SET
      list_id=excluded.list_id,title=excluded.title,notes=excluded.notes,due_millis=excluded.due_millis,has_time=excluded.has_time,
      priority=excluded.priority,project=excluded.project,tags=excluded.tags,remind_millis=excluded.remind_millis,done=excluded.done,
      done_at=excluded.done_at,pinned=excluded.pinned,archived=excluded.archived,deleted_at=excluded.deleted_at,
      updated_at=excluded.updated_at,repeat_rule=excluded.repeat_rule,sort_order=excluded.sort_order,subtasks=excluded.subtasks
  `).run(incoming);

  db.prepare('INSERT INTO sync_log (user_id,device_id,entity,entity_id,action,at) VALUES (?,?,?,?,?,?)')
    .run(userId, incomingRaw.device_id ?? null, 'task', incoming.id, incoming.deleted_at ? 'delete' : 'upsert', Date.now());
  return { id: incoming.id, applied: true };
}

/**
 * Keyset pagination over (updated_at, id).
 *
 * Paging on `updated_at > since` alone loses rows: a restore or a bulk import
 * stamps many tasks with the same millisecond, and a page boundary falling
 * inside that group dragged the cursor past the rest of it — 100 of 600 real
 * tasks never reached the client. The id breaks the tie, and because it is part
 * of an indexable comparison the plan still uses the (user_id, updated_at)
 * index rather than a full scan.
 *
 * `sinceId` is optional so a caller that only knows a timestamp keeps working;
 * it then gets the old behaviour instead of an error.
 */
export function pullTasks(db, userId, since = 0, limit = 500, sinceId = null) {
  const n = Math.min(Number(limit) || 500, 1000);
  const ts = Number(since) || 0;
  const rows = sinceId === null || sinceId === undefined
    ? db.prepare(
      'SELECT * FROM tasks WHERE user_id=? AND updated_at > ? ORDER BY updated_at ASC, id ASC LIMIT ?'
    ).all(userId, ts, n)
    : db.prepare(
      'SELECT * FROM tasks WHERE user_id=? AND (updated_at > ? OR (updated_at = ? AND id > ?)) ORDER BY updated_at ASC, id ASC LIMIT ?'
    ).all(userId, ts, ts, String(sinceId), n);
  return rows.map(rowToTask);
}

/** Cursor to send with the next pull: the last row consumed, or null for an empty page. */
export function nextCursor(rows) {
  if (rows.length === 0) return null;
  const last = rows[rows.length - 1];
  return { since: Number(last.updatedAt) || 0, since_id: last.id };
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
    subtasks: readSubtasks(r.subtasks),
  };
}

/** Stored JSON -> list of {id,title,done,sortOrder}. Missing/corrupt = []. */
function readSubtasks(raw) {
  if (raw === null || raw === undefined || raw === '') return [];
  try {
    const v = JSON.parse(raw);
    if (!Array.isArray(v)) return [];
    return v
      .filter((s) => s && typeof s === 'object' && !Array.isArray(s))
      .map((s, i) => ({
        id: s.id === undefined || s.id === null ? null : String(s.id),
        title: String(s.title ?? ''),
        done: s.done === true,
        sortOrder: Number.isFinite(Number(s.sortOrder)) ? Math.trunc(Number(s.sortOrder)) : i,
      }));
  } catch {
    return [];
  }
}

function safeJsonArray(s) { try { const v = JSON.parse(s || '[]'); return Array.isArray(v) ? v : []; } catch { return []; } }
