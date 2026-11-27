/**
 * Reminder scheduling. Pure logic; no browser APIs here.
 * A reminder never fires twice (firedAt), snoozing reschedules it.
 */
import { dueMoment } from './model.js';
import { combineDateTime } from './dates.js';

export const DEFAULT_GRACE_MINUTES = 5;

function parseLocal(iso) {
  if (!iso) return null;
  // accept 'YYYY-MM-DDTHH:mm' local without timezone
  if (/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/.test(iso)) {
    const [date, time] = iso.split('T');
    const d = combineDateTime(date, time);
    return Number.isNaN(d.getTime()) ? null : d;
  }
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? null : d;
}

/** When should this reminder fire? null if it can't be computed. */
export function reminderMoment(task, reminder) {
  if (reminder.kind === 'absolute') return parseLocal(reminder.at);
  const due = dueMoment(task);
  if (!due) return null;
  return new Date(due.getTime() - (reminder.offsetMinutes ?? 0) * 60000);
}

/**
 * Reminders due at `now`, excluding fired, snoozed-pending, done, deleted.
 * graceMinutes: still fire slightly-past reminders (e.g. app was closed).
 */
export function dueReminders(tasks, now = new Date(), graceMinutes = DEFAULT_GRACE_MINUTES) {
  const out = [];
  const graceMs = graceMinutes * 60000;
  for (const task of tasks) {
    if (task.status === 'done' || task.deletedAt) continue;
    for (const reminder of task.reminders ?? []) {
      if (reminder.firedAt) continue;
      const moment = reminderMoment(task, reminder);
      if (!moment) continue;
      const snoozeUntil = reminder.snoozedUntil ? parseLocal(reminder.snoozedUntil) : null;
      const effective = snoozeUntil && snoozeUntil.getTime() > moment.getTime() ? snoozeUntil : moment;
      const t = effective.getTime();
      if (t > now.getTime()) continue;             // not yet
      if (now.getTime() - t > graceMs) continue;   // too old
      out.push({ task, reminder, moment: effective });
    }
  }
  out.sort((a, b) => a.moment.getTime() - b.moment.getTime());
  return out;
}

export function markReminderFired(task, reminderId, now = new Date()) {
  return {
    ...task,
    updatedAt: now.toISOString(),
    reminders: (task.reminders ?? []).map((r) =>
      r.id === reminderId ? { ...r, firedAt: now.toISOString(), snoozedUntil: null } : r),
  };
}

/** Snooze a reminder for `minutes`. */
export function snoozeReminder(task, reminderId, minutes, now = new Date()) {
  const until = new Date(now.getTime() + minutes * 60000);
  return {
    ...task,
    updatedAt: now.toISOString(),
    reminders: (task.reminders ?? []).map((r) =>
      r.id === reminderId ? { ...r, snoozedUntil: until.toISOString(), firedAt: null } : r),
  };
}
