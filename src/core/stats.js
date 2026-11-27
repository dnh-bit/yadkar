/**
 * Productivity statistics.
 */
import { toISODate, startOfDay, addDays, diffDays } from './dates.js';
import { isOverdue, dueMoment } from './model.js';

function localDayFromISO(iso) {
  if (!iso) return null;
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? null : toISODate(d);
}

export function computeStats(tasks, { now = new Date(), rangeDays = 7 } = {}) {
  const today = startOfDay(now);
  const active = tasks.filter((t) => t.status !== 'done' && !t.deletedAt);
  const done = tasks.filter((t) => t.status === 'done' && !t.deletedAt);

  // completedByDay for the last rangeDays (local calendar days, inclusive of today)
  const completedByDay = {};
  const windowStart = addDays(today, -(rangeDays - 1));
  for (const t of done) {
    const day = localDayFromISO(t.completedAt);
    if (!day) continue;
    const d = startOfDay(new Date(`${day}T00:00:00`));
    if (d.getTime() >= windowStart.getTime() && d.getTime() <= today.getTime()) {
      completedByDay[day] = (completedByDay[day] ?? 0) + 1;
    }
  }
  const completedInRange = Object.values(completedByDay).reduce((a, b) => a + b, 0);

  // streak: consecutive calendar days with >=1 completion, ending today or yesterday
  const daysWithCompletion = new Set(done.map((t) => localDayFromISO(t.completedAt)).filter(Boolean));
  let streak = 0;
  let cursor = today;
  if (!daysWithCompletion.has(toISODate(cursor))) cursor = addDays(cursor, -1); // allow streak not-yet-today
  while (daysWithCompletion.has(toISODate(cursor))) {
    streak += 1;
    cursor = addDays(cursor, -1);
  }

  const byPriority = { none: 0, low: 0, medium: 0, high: 0, urgent: 0 };
  const byProject = {};
  const byTag = {};
  let estimateMinutes = 0;
  let subtasksDone = 0;
  let subtasksTotal = 0;
  for (const t of active) {
    byPriority[t.priority] = (byPriority[t.priority] ?? 0) + 1;
    byProject[t.project] = (byProject[t.project] ?? 0) + 1;
    for (const tag of t.tags ?? []) byTag[tag] = (byTag[tag] ?? 0) + 1;
    estimateMinutes += t.estimateMinutes ?? 0;
    subtasksDone += t.subtasks?.filter((s) => s.done).length ?? 0;
    subtasksTotal += t.subtasks?.length ?? 0;
  }

  const dueToday = active.filter((t) => {
    const m = dueMoment(t);
    return m && toISODate(startOfDay(m)) === toISODate(today);
  }).length;

  return {
    total: tasks.filter((t) => !t.deletedAt).length,
    active: active.length,
    done: done.length,
    overdue: active.filter((t) => isOverdue(t, now)).length,
    dueToday,
    pinned: active.filter((t) => t.pinned).length,
    completedInRange,
    completedByDay,
    streak,
    completionRate: active.length + done.length === 0 ? 0 : done.length / (active.length + done.length),
    estimateMinutes,
    byPriority,
    byProject,
    byTag,
    subtasksDone,
    subtasksTotal,
  };
}

export { diffDays };
