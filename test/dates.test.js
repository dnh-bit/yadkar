import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  toISODate,
  parseDateOnly,
  startOfDay,
  endOfDay,
  addDays,
  addMonths,
  addYears,
  diffDays,
  isSameDay,
  isToday,
  isPastDay,
  monthLength,
  startOfWeek,
  endOfWeek,
  monthGrid,
  relativeDayLabel,
  splitDateTime,
  combineDateTime,
} from '../src/core/dates.js';

test('toISODate formats local YYYY-MM-DD', () => {
  assert.equal(toISODate(new Date(2026, 10, 27, 23, 30)), '2026-11-27');
  assert.equal(toISODate(new Date(2026, 0, 5, 1, 0)), '2026-01-05');
});

test('parseDateOnly builds local date at midnight', () => {
  const d = parseDateOnly('2026-11-27');
  assert.equal(d.getFullYear(), 2026);
  assert.equal(d.getMonth(), 10);
  assert.equal(d.getDate(), 27);
  assert.equal(d.getHours(), 0);
});

test('startOfDay / endOfDay', () => {
  const d = new Date(2026, 10, 27, 13, 45, 12);
  assert.deepEqual(startOfDay(d), new Date(2026, 10, 27, 0, 0, 0, 0));
  assert.deepEqual(endOfDay(d), new Date(2026, 10, 27, 23, 59, 59, 999));
});

test('addDays crosses month and year boundaries', () => {
  assert.equal(toISODate(addDays(parseDateOnly('2026-01-31'), 1)), '2026-02-01');
  assert.equal(toISODate(addDays(parseDateOnly('2026-12-31'), 1)), '2027-01-01');
  assert.equal(toISODate(addDays(parseDateOnly('2026-03-01'), -1)), '2026-02-28');
});

test('addMonths clamps to month length', () => {
  assert.equal(toISODate(addMonths(parseDateOnly('2026-01-31'), 1)), '2026-02-28');
  assert.equal(toISODate(addMonths(parseDateOnly('2024-01-31'), 1)), '2024-02-29'); // leap
  assert.equal(toISODate(addMonths(parseDateOnly('2026-03-31'), -1)), '2026-02-28');
  assert.equal(toISODate(addMonths(parseDateOnly('2026-11-27'), 14)), '2028-01-27');
});

test('addYears clamps Feb 29', () => {
  assert.equal(toISODate(addYears(parseDateOnly('2024-02-29'), 1)), '2025-02-28');
  assert.equal(toISODate(addYears(parseDateOnly('2024-02-29'), 4)), '2028-02-29');
});

test('diffDays counts calendar days ignoring time', () => {
  assert.equal(diffDays(parseDateOnly('2026-11-27'), parseDateOnly('2026-11-30')), 3);
  assert.equal(diffDays(new Date(2026, 10, 27, 23), new Date(2026, 10, 28, 1)), 1);
  assert.equal(diffDays(parseDateOnly('2026-11-30'), parseDateOnly('2026-11-27')), -3);
});

test('isSameDay', () => {
  assert.ok(isSameDay(new Date(2026, 10, 27, 1), new Date(2026, 10, 27, 23)));
  assert.ok(!isSameDay(new Date(2026, 10, 27, 23), new Date(2026, 10, 28, 1)));
});

test('isToday / isPastDay relative to now', () => {
  const now = new Date(2026, 10, 27, 12, 0);
  assert.ok(isToday(new Date(2026, 10, 27, 23), now));
  assert.ok(!isToday(new Date(2026, 10, 28, 0, 1), now));
  assert.ok(isPastDay(new Date(2026, 10, 26, 23), now));
  assert.ok(!isPastDay(new Date(2026, 10, 27, 13), now)); // later today is not past day
});

test('monthLength', () => {
  assert.equal(monthLength(2026, 1), 31); // month is 1-12 here
  assert.equal(monthLength(2024, 2), 29);
  assert.equal(monthLength(2026, 2), 28);
  assert.equal(monthLength(2026, 4), 30);
  assert.equal(monthLength(2026, 12), 31);
});

test('startOfWeek / endOfWeek with configurable first day', () => {
  // 2026-11-27 is a Friday
  const d = parseDateOnly('2026-11-27');
  assert.equal(toISODate(startOfWeek(d, 6)), '2026-11-21'); // week starts Saturday
  assert.equal(toISODate(endOfWeek(d, 6)), '2026-11-27');
  assert.equal(toISODate(startOfWeek(d, 1)), '2026-11-23'); // week starts Monday
  assert.equal(toISODate(endOfWeek(d, 1)), '2026-11-29');
  assert.equal(toISODate(startOfWeek(d, 0)), '2026-11-22'); // week starts Sunday
});

test('monthGrid produces complete weeks covering the month', () => {
  const grid = monthGrid(2026, 10, 6); // November 2026, week starts Saturday (month param 0-based=10)
  assert.ok(grid.length % 7 === 0);
  assert.ok(grid.length >= 28);
  const inMonth = grid.filter((c) => c.inMonth);
  assert.equal(inMonth.length, 30); // November has 30 days
  // grid is sorted ascending by date
  for (let i = 1; i < grid.length; i++) assert.ok(grid[i].date > grid[i - 1].date);
});

test('splitDateTime / combineDateTime', () => {
  const d = new Date(2026, 10, 27, 14, 30, 0);
  const { date, time } = splitDateTime(d);
  assert.equal(date, '2026-11-27');
  assert.equal(time, '14:30');
  assert.deepEqual(combineDateTime('2026-11-27', '14:30'), new Date(2026, 10, 27, 14, 30, 0, 0));
  assert.equal(combineDateTime('2026-11-27', null).getHours(), 0);
});

test('relativeDayLabel', () => {
  const now = new Date(2026, 10, 27, 12, 0);
  assert.equal(relativeDayLabel(new Date(2026, 10, 27, 20), now, 'en'), 'Today');
  assert.equal(relativeDayLabel(new Date(2026, 10, 28, 9), now, 'en'), 'Tomorrow');
  assert.equal(relativeDayLabel(new Date(2026, 10, 26, 9), now, 'en'), 'Yesterday');
  assert.equal(relativeDayLabel(new Date(2026, 10, 27, 20), now, 'fa'), 'امروز');
  assert.equal(relativeDayLabel(new Date(2026, 10, 28, 9), now, 'fa'), 'فردا');
  assert.equal(relativeDayLabel(new Date(2026, 10, 26, 9), now, 'fa'), 'دیروز');
});
