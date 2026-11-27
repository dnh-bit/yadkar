import { test } from 'node:test';
import assert from 'node:assert/strict';
import { parseQuickAdd } from '../src/core/quickadd.js';
import { toISODate } from '../src/core/dates.js';
import { toGregorian } from '../src/core/jalali.js';

const NOW = new Date(2026, 10, 27, 12, 0, 0); // Friday 2026-11-27 12:00
const parse = (s, now = NOW) => parseQuickAdd(s, now);

test('plain title passthrough', () => {
  const r = parse('خرید شیر و نان');
  assert.equal(r.title, 'خرید شیر و نان');
  assert.equal(r.dueAt, null);
  assert.equal(r.priority, 'none');
  assert.deepEqual(r.tags, []);
});

test('#tag and @project extraction', () => {
  const r = parse('خرید نان #خرید @خانه');
  assert.equal(r.title, 'خرید نان');
  assert.deepEqual(r.tags, ['خرید']);
  assert.equal(r.project, 'خانه');
});

test('priority parsing !p1..!p4 and words, Persian + English', () => {
  assert.equal(parse('کار !p1').priority, 'urgent');
  assert.equal(parse('کار !p4').priority, 'low');
  assert.equal(parse('کار !high').priority, 'high');
  assert.equal(parse('کار !فوری').priority, 'urgent');
  assert.equal(parse('کار !بالا').priority, 'high');
  assert.equal(parse('کار اولویت بالا').priority, 'high');
  assert.equal(parse('کار اولویت پایین').priority, 'low');
});

test('today / tomorrow keywords, Persian + English', () => {
  assert.equal(toISODate(new Date(parse('خرید امروز').dueAt)), '2026-11-27');
  assert.equal(toISODate(new Date(parse('خرید فردا').dueAt)), '2026-11-28');
  assert.equal(toISODate(new Date(parse('buy tomorrow').dueAt)), '2026-11-28');
  assert.equal(toISODate(new Date(parse('خرید پس فردا').dueAt)), '2026-11-29');
});

test('weekday names', () => {
  // Friday today; "Monday" -> next Monday 2026-11-30
  assert.equal(toISODate(new Date(parse('خرید دوشنبه').dueAt)), '2026-11-30');
  assert.equal(toISODate(new Date(parse('buy monday').dueAt)), '2026-11-30');
  // Saturday tomorrow
  assert.equal(toISODate(new Date(parse('خرید شنبه').dueAt)), '2026-11-28');
  // Friday today named explicitly -> next Friday (+7)
  assert.equal(toISODate(new Date(parse('خرید جمعه').dueAt)), '2026-12-04');
});

test('next week / next month', () => {
  assert.equal(toISODate(new Date(parse('خرید هفته بعد').dueAt)), '2026-12-04');
  assert.equal(toISODate(new Date(parse('buy next week').dueAt)), '2026-12-04');
  assert.equal(toISODate(new Date(parse('خرید ماه بعد').dueAt)), '2026-12-27');
});

test('"in N days/weeks" with Persian digits', () => {
  assert.equal(toISODate(new Date(parse('خرید ۳ روز دیگر').dueAt)), '2026-11-30');
  assert.equal(toISODate(new Date(parse('buy in 3 days').dueAt)), '2026-11-30');
  assert.equal(toISODate(new Date(parse('خرید ۲ هفته دیگر').dueAt)), '2026-12-11');
});

test('explicit ISO dates', () => {
  assert.equal(toISODate(new Date(parse('خرید 2026-12-01').dueAt)), '2026-12-01');
  const jg = toGregorian(1404, 9, 11);
  const expect = `${jg.gy}-${String(jg.gm).padStart(2, '0')}-${String(jg.gd).padStart(2, '0')}`;
  assert.equal(toISODate(new Date(parse('خرید ۱۴۰۴/۰۹/۱۱').dueAt)), expect); // Jalali numeric date
});

test('time parsing', () => {
  const r1 = parse('جلسه ساعت ۱۴:۳۰');
  assert.equal(new Date(r1.dueAt).getHours(), 14);
  assert.equal(new Date(r1.dueAt).getMinutes(), 30);
  assert.equal(r1.allDay, false);
  const r2 = parse('جلسه فردا ساعت ۹ صبح');
  assert.equal(toISODate(new Date(r2.dueAt)), '2026-11-28');
  assert.equal(new Date(r2.dueAt).getHours(), 9);
  const r3 = parse('جلسه ساعت ۸ شب');
  assert.equal(new Date(r3.dueAt).getHours(), 20);
  const r4 = parse('meeting 5 pm');
  assert.equal(new Date(r4.dueAt).getHours(), 17);
  const r5 = parse('meeting at 16:45');
  assert.equal(new Date(r5.dueAt).getHours(), 16);
  assert.equal(new Date(r5.dueAt).getMinutes(), 45);
});

test('time without explicit date uses today; past time today rolls to... still today', () => {
  const r = parse('جلسه ساعت ۱۰'); // 10:00 already passed at noon; keep today
  assert.equal(toISODate(new Date(r.dueAt)), '2026-11-27');
  assert.equal(new Date(r.dueAt).getHours(), 10);
});

test('recurrence parsing', () => {
  assert.equal(parse('ورزش هر روز').recurrence.freq, 'daily');
  assert.equal(parse('ورزش daily').recurrence.freq, 'daily');
  assert.equal(parse('ورزش هر ۳ روز').recurrence.interval, 3);
  assert.equal(parse('ورزش هر هفته').recurrence.freq, 'weekly');
  const w = parse('ورزش هر هفته دوشنبه');
  assert.equal(w.recurrence.freq, 'weekly');
  assert.deepEqual(w.recurrence.byWeekday, [1]);
  assert.equal(parse('ورزش هر ماه').recurrence.freq, 'monthly');
  assert.equal(parse('ورزش هر سال').recurrence.freq, 'yearly');
});

test('reminder parsing', () => {
  const r = parse('جلسه فردا ساعت ۹ یادآوری ۳۰ دقیقه قبل');
  assert.equal(r.reminders.length, 1);
  assert.equal(r.reminders[0].kind, 'offset');
  assert.equal(r.reminders[0].offsetMinutes, 30);
  const r2 = parse('جلسه remind me 1 hour before');
  assert.equal(r2.reminders[0].offsetMinutes, 60);
  const r3 = parse('جلسه یادآوری ۱ روز قبل');
  assert.equal(r3.reminders[0].offsetMinutes, 1440);
});

test('clean title removes extracted tokens', () => {
  const r = parse('خرید نان فردا ساعت ۵ !بالا #خرید @خانه هر روز');
  assert.equal(r.title, 'خرید نان');
});

test('Persian digits normalized in times', () => {
  const r = parse('جلسه ساعت ۹:۴۵');
  assert.equal(new Date(r.dueAt).getHours(), 9);
  assert.equal(new Date(r.dueAt).getMinutes(), 45);
});
