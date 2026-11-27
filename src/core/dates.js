/**
 * Local-time date utilities. Dates stored as 'YYYY-MM-DD', times as 'HH:mm'.
 */

export function pad2(n) { return String(n).padStart(2, '0'); }

/** Format a Date as local 'YYYY-MM-DD'. */
export function toISODate(d) {
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;
}

/** Format a Date as local 'HH:mm'. */
export function toISOTime(d) { return `${pad2(d.getHours())}:${pad2(d.getMinutes())}`; }

/** Parse 'YYYY-MM-DD' to a local Date at 00:00. */
export function parseDateOnly(iso) {
  const [y, m, d] = String(iso).split('-').map(Number);
  return new Date(y, m - 1, d, 0, 0, 0, 0);
}

/** Parse 'HH:mm' -> {h, m}. */
export function parseTime(time) {
  const [h, m] = String(time ?? '').split(':').map(Number);
  return { h: h || 0, m: m || 0 };
}

export function startOfDay(d) { return new Date(d.getFullYear(), d.getMonth(), d.getDate(), 0, 0, 0, 0); }
export function endOfDay(d) { return new Date(d.getFullYear(), d.getMonth(), d.getDate(), 23, 59, 59, 999); }

export function addDays(d, n) {
  const r = new Date(d.getTime());
  r.setDate(r.getDate() + n);
  return r;
}

export function monthLength(year, month1to12) { return new Date(year, month1to12, 0).getDate(); }

/** Add calendar months, clamping day-of-month to the target month length. */
export function addMonths(d, n) {
  const day = d.getDate();
  const r = new Date(d.getFullYear(), d.getMonth() + n, 1, d.getHours(), d.getMinutes(), d.getSeconds(), d.getMilliseconds());
  const len = monthLength(r.getFullYear(), r.getMonth() + 1);
  r.setDate(Math.min(day, len));
  return r;
}

/** Add calendar years, clamping Feb 29. */
export function addYears(d, n) { return addMonths(d, n * 12); }

/** Whole calendar days between two dates (b - a), ignoring time. */
export function diffDays(a, b) {
  const ms = startOfDay(b).getTime() - startOfDay(a).getTime();
  return Math.round(ms / 86400000);
}

export function isSameDay(a, b) {
  return a.getFullYear() === b.getFullYear() && a.getMonth() === b.getMonth() && a.getDate() === b.getDate();
}

export function isToday(d, now = new Date()) { return isSameDay(d, now); }

/** True if the calendar day of d is strictly before today. */
export function isPastDay(d, now = new Date()) { return diffDays(d, now) > 0; }

/** Start of week. firstDayOfWeek: 0=Sunday..6=Saturday. */
export function startOfWeek(d, firstDayOfWeek = 6) {
  const day = d.getDay();
  const shift = (day - firstDayOfWeek + 7) % 7;
  return startOfDay(addDays(d, -shift));
}

export function endOfWeek(d, firstDayOfWeek = 6) { return endOfDay(addDays(startOfWeek(d, firstDayOfWeek), 6)); }

/**
 * Calendar month grid. month0 is 0-based month. Returns complete weeks
 * (multiples of 7) with {date, inMonth} sorted ascending; padding days
 * from adjacent months have inMonth=false. firstDayOfWeek: 0=Sun..6=Sat.
 */
export function monthGrid(year, month0, firstDayOfWeek = 6) {
  const first = new Date(year, month0, 1);
  const start = startOfWeek(first, firstDayOfWeek);
  const grid = [];
  const total = monthLength(year, month0 + 1);
  // number of cells = complete weeks covering [start, last day of month]
  const last = new Date(year, month0, total);
  const end = endOfWeek(last, firstDayOfWeek);
  const cells = Math.round((startOfDay(end).getTime() - startOfDay(start).getTime()) / 86400000) + 1;
  for (let i = 0; i < cells; i++) {
    const date = addDays(start, i);
    grid.push({ date, inMonth: date.getMonth() === month0 && date.getFullYear() === year });
  }
  return grid;
}

export function splitDateTime(d) { return { date: toISODate(d), time: toISOTime(d) }; }

/** Combine 'YYYY-MM-DD' + optional 'HH:mm' into local Date. */
export function combineDateTime(date, time) {
  const base = parseDateOnly(date);
  if (!time) return base;
  const { h, m } = parseTime(time);
  return new Date(base.getFullYear(), base.getMonth(), base.getDate(), h, m, 0, 0);
}

/** 'Today'/'Tomorrow'/'Yesterday' or null when not adjacent. */
export function relativeDayLabel(d, now = new Date(), lang = 'en') {
  const diff = diffDays(now, d);
  const labels = lang === 'fa'
    ? { 0: 'امروز', 1: 'فردا', '-1': 'دیروز' }
    : { 0: 'Today', 1: 'Tomorrow', '-1': 'Yesterday' };
  return labels[String(diff)] ?? null;
}
