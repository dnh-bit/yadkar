/**
 * Task model.
 */
import { newId } from './ids.js';
import { combineDateTime, endOfDay, splitDateTime, toISODate } from './dates.js';
import { createRecurrence, nextOccurrence } from './recurrence.js';

export const PRIORITIES = ['none', 'low', 'medium', 'high', 'urgent'];
export const TASK_STATUSES = ['todo', 'doing', 'done'];
export const PROJECT_INBOX = 'Inbox';
export const REMINDER_KINDS = ['offset', 'absolute'];

const PRIORITY_RANK = { none: 0, low: 1, medium: 2, high: 3, urgent: 4 };
export const priorityRank = (p) => PRIORITY_RANK[p] ?? 0;

const DUE_RE = /^\d{4}-\d{2}-\d{2}(T\d{2}:\d{2}(:\d{2})?)?$/;

export function createSubtask(title, done = false) {
  return { id: newId(), title: String(title ?? '').trim(), done: Boolean(done), order: 0 };
}

function normalizeTags(tags) {
  if (!Array.isArray(tags)) return [];
  const seen = new Set();
  const out = [];
  for (const tag of tags) {
    const t = String(tag ?? '').trim();
    if (!t) continue;
    const key = t.toLowerCase();
    if (seen.has(key)) continue;
    seen.add(key);
    out.push(t);
  }
  return out;
}

function normalizeReminder(r) {
  const kind = REMINDER_KINDS.includes(r?.kind) ? r.kind : 'offset';
  return {
    id: r?.id ? String(r.id) : newId(),
    kind,
    offsetMinutes: Number.isFinite(Number(r?.offsetMinutes)) ? Math.round(Number(r.offsetMinutes)) : 0,
    at: kind === 'absolute' && typeof r?.at === 'string' ? r.at : null,
    firedAt: typeof r?.firedAt === 'string' ? r.firedAt : null,
    snoozedUntil: typeof r?.snoozedUntil === 'string' ? r.snoozedUntil : null,
  };
}

function normalizeDueAt(dueAt) {
  if (dueAt == null || dueAt === '') return null;
  const s = String(dueAt);
  if (!DUE_RE.test(s)) return null;
  // pad missing seconds
  if (/T\d{2}:\d{2}$/.test(s)) return `${s}:00`;
  if (/^\d{4}-\d{2}-\d{2}$/.test(s)) return s; // date-only (all-day)
  return s;
}

export function createTask(partial = {}, now = new Date()) {
  const isoNow = (now instanceof Date ? now : new Date(now)).toISOString();
  const title = String(partial.title ?? '').trim();
  const dueAt = normalizeDueAt(partial.dueAt ?? null);
  const allDay = partial.allDay == null ? !/T\d{2}:\d{2}/.test(dueAt ?? '') : Boolean(partial.allDay);
  return {
    id: partial.id ? String(partial.id) : newId(),
    title,
    notes: String(partial.notes ?? ''),
    project: String(partial.project ?? PROJECT_INBOX).trim() || PROJECT_INBOX,
    tags: normalizeTags(partial.tags ?? []),
    status: TASK_STATUSES.includes(partial.status) ? partial.status : 'todo',
    priority: PRIORITIES.includes(partial.priority) ? partial.priority : 'none',
    dueAt,
    allDay,
    startAt: normalizeDueAt(partial.startAt ?? null),
    reminders: Array.isArray(partial.reminders) ? partial.reminders.map(normalizeReminder) : [],
    recurrence: partial.recurrence ? createRecurrence(partial.recurrence) : null,
    recurrenceDone: Number.isInteger(partial.recurrenceDone) ? partial.recurrenceDone : 0,
    subtasks: Array.isArray(partial.subtasks)
      ? partial.subtasks.map((s, i) => ({ ...createSubtask(s.title ?? s, s.done ?? false), order: s.order ?? i, id: s.id ? String(s.id) : newId() }))
      : [],
    estimateMinutes: Number.isFinite(Number(partial.estimateMinutes)) && partial.estimateMinutes != null ? Math.max(0, Math.round(Number(partial.estimateMinutes))) : null,
    pinned: Boolean(partial.pinned),
    order: Number.isFinite(Number(partial.order)) ? Number(partial.order) : 0,
    createdAt: typeof partial.createdAt === 'string' ? partial.createdAt : isoNow,
    updatedAt: typeof partial.updatedAt === 'string' ? partial.updatedAt : isoNow,
    completedAt: typeof partial.completedAt === 'string' ? partial.completedAt : null,
    deletedAt: typeof partial.deletedAt === 'string' ? partial.deletedAt : null,
    archivedAt: typeof partial.archivedAt === 'string' ? partial.archivedAt : null,
  };
}

export function validateTask(task) {
  const errors = [];
  if (!task || typeof task !== 'object') return { ok: false, errors: ['not an object'] };
  if (!String(task.title ?? '').trim()) errors.push('title required');
  if (task.dueAt != null && !DUE_RE.test(String(task.dueAt))) errors.push('invalid dueAt');
  if (task.priority != null && !PRIORITIES.includes(task.priority)) errors.push('invalid priority');
  if (task.status != null && !TASK_STATUSES.includes(task.status)) errors.push('invalid status');
  return { ok: errors.length === 0, errors };
}

export function applyTaskPatch(task, patch, now = new Date()) {
  const { id, createdAt, ...safe } = patch ?? {};
  return createTask({ ...task, ...safe, id: task.id, createdAt: task.createdAt, updatedAt: now.toISOString() }, now);
}

export function setSubtaskDone(task, subtaskId, done, now = new Date()) {
  const subtasks = task.subtasks.map((s) => (s.id === subtaskId ? { ...s, done: Boolean(done) } : s));
  return applyTaskPatch(task, { subtasks }, now);
}

export function subtaskProgress(task) {
  const total = task.subtasks.length;
  const done = task.subtasks.filter((s) => s.done).length;
  return { done, total, ratio: total === 0 ? 0 : done / total };
}

/** Due moment as Date; all-day tasks are due at end of day. Null if no due. */
export function dueMoment(task) {
  if (!task.dueAt) return null;
  const raw = task.dueAt;
  let d;
  if (/^\d{4}-\d{2}-\d{2}$/.test(raw)) {
    d = combineDateTime(raw, null);
  } else {
    const [date, time] = raw.split('T');
    d = combineDateTime(date, (time ?? '').slice(0, 5));
  }
  if (Number.isNaN(d.getTime())) return null;
  if (task.allDay) return endOfDay(d);
  return d;
}

export function isOverdue(task, now = new Date()) {
  if (task.status === 'done' || task.deletedAt) return false;
  const m = dueMoment(task);
  return m != null && m.getTime() < now.getTime();
}

/**
 * Mark complete. For recurring tasks, produce `next` occurrence.
 * Returns { task, next }.
 */
export function toggleComplete(task, now = new Date()) {
  const isoNow = (now instanceof Date ? now : new Date(now)).toISOString();
  if (task.status === 'done') {
    return { task: applyTaskPatch(task, { status: 'todo', completedAt: null }, now), next: null };
  }
  const doneTask = applyTaskPatch(task, { status: 'done', completedAt: isoNow }, now);
  let next = null;
  if (task.recurrence) {
    const due = dueMoment(task) ?? (now instanceof Date ? now : new Date(now));
    const from = task.recurrence.mode === 'completion' ? (now instanceof Date ? now : new Date(now)) : due;
    const nextDue = nextOccurrence(task.recurrence, from, { occurrenceIndex: task.recurrenceDone + 2 });
    if (nextDue) {
      // Preserve time-of-day & allDay; reset reminders' fired state.
      const { date, time } = splitDateTime(nextDue);
      const dueAt = task.allDay ? date : `${date}T${time}:00`;
      next = createTask({
        ...task,
        id: newId(),
        status: 'todo',
        completedAt: null,
        createdAt: isoNow,
        updatedAt: isoNow,
        dueAt,
        recurrenceDone: task.recurrenceDone + 1,
        reminders: task.reminders.map((r) => ({ ...r, firedAt: null, snoozedUntil: null })),
      }, now);
    }
  }
  return { task: doneTask, next };
}

export { toISODate };
