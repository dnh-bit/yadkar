/**
 * Natural-language quick-add parsing (Persian + English).
 *
 * Extracts #tags, @project, priority (!p1..!p4, !high/!فوری/اولویت بالا...),
 * dates (today/فردا, weekdays, ISO, Jalali, month names, "in N days"),
 * times (ساعت ۹, 14:30, 5pm, صبح/ظهر/عصر/شب), recurrence (هر روز/هر هفته...),
 * and reminders (یادآوری ۳۰ دقیقه قبل / remind me 1 hour before).
 */
import { normalizeDigits } from './text.js';
import { addDays, addMonths, addYears, combineDateTime, toISODate, toISOTime, parseDateOnly } from './dates.js';
import { createRecurrence } from './recurrence.js';
import { toGregorian, toJalaali, JALAALI_MONTH_NAMES_FA } from './jalali.js';

const FA = '\\u0600-\\u06FF\\u200C';
const WORD = `[^\\s#@!،,.؛;:()\\[\\]{}]+`;

const WEEKDAYS_FA = [
  { names: ['یکشنبه', 'یک شنبه', 'sunday', 'sun'], day: 0 },
  { names: ['دوشنبه', 'monday', 'mon'], day: 1 },
  { names: ['سه‌شنبه', 'سه شنبه', 'سهشنبه', 'tuesday', 'tue', 'tues'], day: 2 },
  { names: ['چهارشنبه', 'چهار شنبه', 'wednesday', 'wed'], day: 3 },
  { names: ['پنجشنبه', 'پنج‌شنبه', 'پنج شنبه', 'thursday', 'thu', 'thurs'], day: 4 },
  { names: ['جمعه', 'friday', 'fri'], day: 5 },
  { names: ['شنبه', 'saturday', 'sat'], day: 6 },
];

const DAYPARTS = [
  { names: ['صبح', 'morning'], hour: 9, adjust: 'am' },
  { names: ['ظهر', 'noon', 'afternoon'], hour: 12, adjust: 'noon' },
  { names: ['عصر', 'evening'], hour: 15, adjust: 'pm' },
  { names: ['شب', 'night'], hour: 20, adjust: 'pm' },
];

const PRIORITY_WORDS = [
  { names: ['!p1', '!urgent', '!فوری', '!اولویت فوری'], priority: 'urgent' },
  { names: ['!p2', '!high', '!بالا', '!اولویت بالا'], priority: 'high' },
  { names: ['!p3', '!medium', '!متوسط', '!اولویت متوسط'], priority: 'medium' },
  { names: ['!p4', '!low', '!پایین', '!اولویت پایین'], priority: 'low' },
  { names: ['!none', '!عادی', '!بدون اولویت'], priority: 'none' },
];

const escapeRe = (s) => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
const boundary = (pattern) => `(?<![^\\s#@!])(?:${pattern})(?![^\\s#@!،,.؛;:])`;

function stripWord(work, word) {
  const re = new RegExp(boundary(escapeRe(word)), 'giu');
  const matches = work.match(re);
  if (matches) work = work.replace(re, ' ');
  return { work, matched: !!matches };
}

function findWord(work, words) {
  for (const w of words) {
    const re = new RegExp(boundary(escapeRe(w)), 'giu');
    if (re.test(work)) return w;
  }
  return null;
}

function stripWordAny(work, words) {
  let matched = false;
  for (const w of words) {
    const re = new RegExp(boundary(escapeRe(w)), 'giu');
    if (re.test(work)) { work = work.replace(re, ' '); matched = true; }
  }
  return { work, matched };
}

const MINUTES_PER = { minute: 1, minutes: 1, min: 1, mins: 1, 'دقیقه': 1, hour: 60, hours: 60, hr: 60, hrs: 60, 'ساعت': 60, day: 1440, days: 1440, 'روز': 1440, week: 10080, weeks: 10080, 'هفته': 10080 };

function parseReminders(work) {
  const reminders = [];
  // numbered: remind me N <unit> before / یادآوری N <unit> قبل
  const reNum = new RegExp(
    `(?:remind me|یادآوری|یاداوری)\\s+(\\d+)\\s*(${Object.keys(MINUTES_PER).join('|')})\\s*(?:before|قبل)`,
    'giu',
  );
  let m;
  while ((m = reNum.exec(work)) !== null) {
    const n = Number(m[1]);
    const unit = MINUTES_PER[m[2].toLowerCase()] ?? MINUTES_PER[m[2]] ?? 1;
    reminders.push({ kind: 'offset', offsetMinutes: n * unit });
  }
  work = work.replace(reNum, ' ');
  // plain: یادآوری / remind me → at time
  const rePlain = new RegExp(boundary('remind me|یادآوری|یاداوری'), 'giu');
  if (rePlain.test(work)) { reminders.push({ kind: 'offset', offsetMinutes: 0 }); work = work.replace(rePlain, ' '); }
  return { work, reminders };
}

function parseRecurrence(work) {
  let rec = null;
  // explicit "every N X" / "هر N X"
  const reEvery = /(?:every|هر)\s*(\d+)?\s*(day|days|week|weeks|month|months|year|years|روز|هفته|ماه|سال)s?/giu;
  let m = reEvery.exec(work);
  if (m) {
    const n = m[1] ? Number(m[1]) : 1;
    const unit = m[2].toLowerCase();
    const freqMap = { day: 'daily', days: 'daily', 'روز': 'daily', week: 'weekly', weeks: 'weekly', 'هفته': 'weekly', month: 'monthly', months: 'monthly', 'ماه': 'monthly', year: 'yearly', years: 'yearly', 'سال': 'yearly' };
    rec = createRecurrence({ freq: freqMap[unit] ?? 'daily', interval: n });
    work = work.replace(m[0], ' ');
  }
  if (!rec) {
    // هر روز / هر هفته / هر ماه / هر سال / daily / weekly / monthly / yearly
    const simple = [
      { words: ['هر روز', 'هرروز', 'daily'], freq: 'daily' },
      { words: ['هر هفته', 'هرهفته', 'weekly'], freq: 'weekly' },
      { words: ['هر ماه', 'هرماه', 'monthly'], freq: 'monthly' },
      { words: ['هر سال', 'هرسال', 'yearly', 'annually'], freq: 'yearly' },
    ];
    for (const s of simple) {
      const found = findWord(work, s.words);
      if (found) { rec = createRecurrence({ freq: s.freq }); const r = stripWord(work, found); work = r.work; break; }
    }
  }
  if (rec && rec.freq === 'weekly') {
    // weekday after "هر هفته X" / "every week X"
    for (const wd of WEEKDAYS_FA) {
      const found = findWord(work, wd.names);
      if (found) { rec.byWeekday = [wd.day]; const r = stripWord(work, found); work = r.work; break; }
    }
  }
  if (rec && rec.freq === 'monthly') {
    const reDay = /(?:روز|day)\s*(\d{1,2})/iu;
    const dm = reDay.exec(work);
    if (dm) { rec.byMonthDay = Number(dm[1]); work = work.replace(dm[0], ' '); }
  }
  return { work, recurrence: rec };
}

function nextWeekday(from, targetDay) {
  const day = from.getDay();
  let shift = (targetDay - day + 7) % 7;
  if (shift === 0) shift = 7; // strictly after today
  return addDays(from, shift);
}

function parseDateWord(work, now) {
  // returns {work, date} ; date = local midnight Date or null
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());

  // explicit ISO / numeric full-year dates first
  let m = /(\d{4})-(\d{1,2})-(\d{1,2})/.exec(work);
  if (m) {
    const d = new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]));
    return { work: work.replace(m[0], ' '), date: d };
  }
  m = /(\d{4})\/(\d{1,2})\/(\d{1,2})/.exec(work);
  if (m) {
    const year = Number(m[1]);
    let d;
    if (year >= 1600) d = new Date(year, Number(m[2]) - 1, Number(m[3])); // Gregorian
    else { const g = toGregorian(year, Number(m[2]), Number(m[3])); d = new Date(g.gy, g.gm - 1, g.gd); } // Jalali
    return { work: work.replace(m[0], ' '), date: d };
  }

  // Persian month names: "۵ فروردین ۱۴۰۴" / "فروردین ۵" / "۵ فروردین"
  const monthNames = JALAALI_MONTH_NAMES_FA.join('|');
  const reJalaliName = new RegExp(`(?:(\\d{1,2})\\s+(${monthNames})|(${monthNames})\\s+(\\d{1,2}))(?:\\s+(\\d{4}))?`, 'iu');
  m = reJalaliName.exec(work);
  if (m) {
    const day = Number(m[1] ?? m[4] ?? 1);
    const monthName = m[2] ?? m[3];
    const month = JALAALI_MONTH_NAMES_FA.indexOf(monthName) + 1;
    const jy = m[5] ? Number(m[5]) : toJalaali(today).jy;
    const g = toGregorian(jy, month, day);
    return { work: work.replace(m[0], ' '), date: new Date(g.gy, g.gm - 1, g.gd) };
  }

  // relative N units: "N روز دیگر" / "in N days"
  m = /(\d+)\s*(روز|هفته|ماه|سال|day|days|week|weeks|month|months|year|years)\s*(دیگر|بعد|later|from now)?/iu.exec(work);
  // require the trailing keyword to avoid stealing recurrence tokens
  if (m && m[3]) {
    const n = Number(m[1]);
    const unit = m[2].toLowerCase();
    let d;
    if (unit === 'روز' || unit === 'day' || unit === 'days') d = addDays(today, n);
    else if (unit === 'هفته' || unit === 'week' || unit === 'weeks') d = addDays(today, n * 7);
    else if (unit === 'ماه' || unit === 'month' || unit === 'months') d = addMonths(today, n);
    else d = addYears(today, n);
    return { work: work.replace(m[0], ' '), date: d };
  }
  m = /in\s+(\d+)\s+(day|days|week|weeks|month|months|year|years)/iu.exec(work);
  if (m) {
    const n = Number(m[1]); const unit = m[2].toLowerCase();
    let d;
    if (unit.startsWith('day')) d = addDays(today, n);
    else if (unit.startsWith('week')) d = addDays(today, n * 7);
    else if (unit.startsWith('month')) d = addMonths(today, n);
    else d = addYears(today, n);
    return { work: work.replace(m[0], ' '), date: d };
  }

  // keywords
  const keywords = [
    { words: ['پس فردا', 'پس‌فردا', 'پسفردا', 'day after tomorrow'], offset: 2 },
    { words: ['امروز', 'today'], offset: 0 },
    { words: ['فردا', 'tomorrow'], offset: 1 },
    { words: ['دیروز', 'yesterday'], offset: -1 },
  ];
  for (const k of keywords) {
    const found = findWord(work, k.words);
    if (found) { const r = stripWord(work, found); return { work: r.work, date: addDays(today, k.offset) }; }
  }

  // next week / next month / next year
  if (findWord(work, ['هفته بعد', 'هفته آینده', 'next week'])) {
    const found = findWord(work, ['هفته بعد', 'هفته آینده', 'next week']);
    return { work: stripWord(work, found).work, date: addDays(today, 7) };
  }
  if (findWord(work, ['ماه بعد', 'ماه آینده', 'next month'])) {
    const found = findWord(work, ['ماه بعد', 'ماه آینده', 'next month']);
    return { work: stripWord(work, found).work, date: addMonths(today, 1) };
  }
  if (findWord(work, ['سال بعد', 'سال آینده', 'next year'])) {
    const found = findWord(work, ['سال بعد', 'سال آینده', 'next year']);
    return { work: stripWord(work, found).work, date: addYears(today, 1) };
  }

  // weekday names
  for (const wd of WEEKDAYS_FA) {
    const found = findWord(work, wd.names);
    if (found) {
      // ensure "هر" recurrence already consumed; plain weekday => next occurrence
      const r = stripWord(work, found);
      return { work: r.work, date: nextWeekday(today, wd.day) };
    }
  }

  return { work, date: null };
}

function parseTime(work) {
  // returns {work, time:{h,m}|null, daypart}
  let h = null; let min = null; let daypart = null;

  // daypart words
  for (const dp of DAYPARTS) {
    const found = findWord(work, dp.names);
    if (found) { daypart = dp; work = stripWord(work, found).work; }
  }

  // ساعت N(.|:)M / at N(:M) / bare N:M
  let m = /ساعت\s*(\d{1,2})(?:\s*[:.،]\s*(\d{1,2}))?/iu.exec(work);
  if (m) { h = Number(m[1]); min = m[2] ? Number(m[2]) : 0; work = work.replace(m[0], ' '); }
  if (h == null) {
    m = /\bat\s+(\d{1,2})(?::(\d{2}))?/i.exec(work);
    if (m) { h = Number(m[1]); min = m[2] ? Number(m[2]) : 0; work = work.replace(m[0], ' '); }
  }
  if (h == null) {
    m = /(?<![\d:])(\d{1,2}):(\d{2})(?![\d:])/.exec(work);
    if (m) { h = Number(m[1]); min = Number(m[2]); work = work.replace(m[0], ' '); }
  }
  // 12h am/pm
  if (h == null) {
    m = /(\d{1,2})\s*(am|pm|a\.m\.|p\.m\.)/i.exec(work);
    if (m) {
      h = Number(m[1]); min = 0;
      const isPm = m[2].toLowerCase().startsWith('p');
      if (isPm && h < 12) h += 12; if (!isPm && h === 12) h = 0;
      work = work.replace(m[0], ' ');
    }
  }
  // ساعت N قبل... already time; also "ساعت N" handled. Latin "N o'clock"? skip.

  if (h == null && daypart) { h = daypart.hour; min = 0; }
  if (h != null && daypart) {
    if ((daypart.adjust === 'pm') && h < 12) h += 12;
    if (daypart.adjust === 'am' && h === 12) h = 0;
    if (daypart.adjust === 'noon' && h === 12) h = 12;
  }
  // clamp
  if (h != null) { h = Math.min(23, Math.max(0, h)); min = Math.min(59, Math.max(0, min ?? 0)); }
  return { work, time: h == null ? null : { h, m: min ?? 0 } };
}

export function parseQuickAdd(text, now = new Date()) {
  let work = normalizeDigits(String(text ?? '')).replace(/\u200C/g, ' ');

  // 1) reminders
  let reminders; ({ work, reminders } = parseReminders(work));
  reminders = reminders.map((r) => ({ id: undefined, firedAt: null, snoozedUntil: null, ...r }));

  // 2) recurrence
  let recurrence; ({ work, recurrence } = parseRecurrence(work));

  // 3) tags
  const tags = [];
  work = work.replace(new RegExp(`#(${WORD})`, 'gu'), (_, tag) => { tags.push(tag.replace(/[،,.؛;:]+$/u, '')); return ' '; });

  // 4) project
  let project = null;
  work = work.replace(new RegExp(`@(${WORD})`, 'gu'), (_, name) => { if (!project) project = name.replace(/[،,.؛;:]+$/u, ''); return ' '; });

  // 5) priority
  let priority = 'none';
  for (const p of PRIORITY_WORDS) {
    const found = findWord(work, p.names);
    if (found) { priority = p.priority; work = stripWord(work, found).work; break; }
  }
  // "اولویت X" without !
  const rePrioWord = /اولویت\s*(فوری|بالا|متوسط|پایین|عادی|urgent|high|medium|low|none)/iu;
  const pm = rePrioWord.exec(work);
  if (pm) {
    const v = pm[1].toLowerCase();
    const map = { 'فوری': 'urgent', 'urgent': 'urgent', 'بالا': 'high', 'high': 'high', 'متوسط': 'medium', 'medium': 'medium', 'پایین': 'low', 'low': 'low', 'عادی': 'none', 'none': 'none' };
    priority = map[v] ?? map[pm[1]] ?? priority;
    work = work.replace(pm[0], ' ');
  }

  // 6) time then date (time first so bare "N:M" isn't mistaken for date)
  let time; ({ work, time } = parseTime(work));
  let date; ({ work, date } = parseDateWord(work, now));
  // re-scan time if date stripped something before it
  if (!time) { const t2 = parseTime(work); if (t2.time) { time = t2.time; work = t2.work; } }

  let dueAt = null; let allDay = true;
  if (date || time) {
    const base = date ?? new Date(now.getFullYear(), now.getMonth(), now.getDate());
    const combined = combineDateTime(toISODate(base), time ? `${String(time.h).padStart(2, '0')}:${String(time.m).padStart(2, '0')}` : null);
    dueAt = `${toISODate(combined)}T${toISOTime(combined)}:00`;
    allDay = !time;
  }

  const title = work.replace(/\s+/g, ' ').replace(/^[\s،,.؛;:!؟?]+|[\s،,.؛;:!؟?]+$/gu, '').trim();

  return {
    title,
    dueAt,
    allDay,
    priority,
    tags,
    project,
    recurrence,
    reminders,
  };
}
