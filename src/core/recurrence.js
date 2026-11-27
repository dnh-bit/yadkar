/**
 * Recurring task scheduling.
 */
import { addDays, addMonths, addYears, monthLength, startOfWeek, startOfDay, parseDateOnly, toISODate } from './dates.js';

export const RECURRENCE_FREQS = ['daily', 'weekly', 'monthly', 'yearly'];
export const RECURRENCE_MODES = ['schedule', 'completion'];

export function createRecurrence(partial = {}) {
  const freq = RECURRENCE_FREQS.includes(partial.freq) ? partial.freq : 'daily';
  const interval = Number.isFinite(partial.interval) && partial.interval >= 1 ? Math.floor(partial.interval) : 1;
  const byWeekday = Array.isArray(partial.byWeekday)
    ? [...new Set(partial.byWeekday.filter((d) => Number.isInteger(d) && d >= 0 && d <= 6))].sort((a, b) => a - b)
    : [];
  const byMonthDay = Number.isInteger(partial.byMonthDay) && partial.byMonthDay >= 1 && partial.byMonthDay <= 31 ? partial.byMonthDay : null;
  const endDate = typeof partial.endDate === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(partial.endDate) ? partial.endDate : null;
  const count = Number.isInteger(partial.count) && partial.count >= 1 ? partial.count : null;
  const mode = RECURRENCE_MODES.includes(partial.mode) ? partial.mode : 'schedule';
  return { freq, interval, byWeekday, byMonthDay, endDate, count, mode };
}

const clampDay = (day, year, month0) => Math.min(day, monthLength(year, month0 + 1));

function nextWeekly(from, rec) {
  const interval = rec.interval || 1;
  const fdow = rec.firstDayOfWeek ?? 1;
  const days = rec.byWeekday?.length ? rec.byWeekday : [from.getDay()];
  const fromWeek = startOfDay(startOfWeek(from, fdow)).getTime();
  for (let i = 1; i <= interval * 7 + 7; i++) {
    const cand = addDays(from, i);
    if (!days.includes(cand.getDay())) continue;
    const candWeek = startOfDay(startOfWeek(cand, fdow)).getTime();
    const weeksDiff = Math.round((candWeek - fromWeek) / 86400000 / 7);
    if (weeksDiff % interval !== 0) continue;
    return cand;
  }
  // Fallback: + interval weeks keeping weekday
  return addDays(from, interval * 7);
}

function nextMonthly(from, rec) {
  const interval = rec.interval || 1;
  const day = rec.byMonthDay ?? from.getDate();
  const target = new Date(
    from.getFullYear(), from.getMonth() + interval, 1,
    from.getHours(), from.getMinutes(), from.getSeconds(), from.getMilliseconds(),
  );
  target.setDate(clampDay(day, target.getFullYear(), target.getMonth()));
  return target;
}

/**
 * Next occurrence strictly after `from`, or null if recurrence ended.
 * opts.occurrenceIndex: 1-based index of the upcoming occurrence (for `count`).
 * opts.fromCompletion: `from` is a completion time (mode 'completion').
 */
export function nextOccurrence(rec, from, opts = {}) {
  const r = createRecurrence(rec);
  const base = from instanceof Date ? from : new Date(from);
  if (Number.isNaN(base.getTime())) return null;

  let next;
  switch (r.freq) {
    case 'daily': next = addDays(base, r.interval); break;
    case 'weekly': next = nextWeekly(base, r); break;
    case 'monthly': next = nextMonthly(base, r); break;
    case 'yearly': next = addYears(base, r.interval); break;
    default: next = addDays(base, r.interval); break;
  }

  if (r.endDate) {
    const endDay = parseDateOnly(r.endDate);
    if (startOfDay(next).getTime() > endDay.getTime()) return null;
  }
  if (r.count != null) {
    const idx = Number.isInteger(opts.occurrenceIndex) ? opts.occurrenceIndex : 2;
    if (idx > r.count) return null;
  }
  return next;
}

/** Convenience: ISO 'YYYY-MM-DD' of next occurrence. */
export function nextOccurrenceISO(rec, from, opts = {}) {
  const n = nextOccurrence(rec, from, opts);
  return n ? toISODate(n) : null;
}
