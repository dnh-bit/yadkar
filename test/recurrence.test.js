import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createRecurrence, nextOccurrence, RECURRENCE_FREQS } from '../src/core/recurrence.js';
import { parseDateOnly, toISODate, combineDateTime } from '../src/core/dates.js';

const D = (s, time = null) => (time ? combineDateTime(s, time) : parseDateOnly(s));
const ISO = (d) => `${toISODate(d)} ${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;

test('RECURRENCE_FREQS', () => {
  assert.deepEqual(RECURRENCE_FREQS, ['daily', 'weekly', 'monthly', 'yearly']);
});

test('daily interval', () => {
  const rec = createRecurrence({ freq: 'daily', interval: 1 });
  assert.equal(toISODate(nextOccurrence(rec, D('2026-11-27'))), '2026-11-28');
  const rec3 = createRecurrence({ freq: 'daily', interval: 3 });
  assert.equal(toISODate(nextOccurrence(rec3, D('2026-11-27'))), '2026-11-30');
});

test('daily preserves time of day', () => {
  const rec = createRecurrence({ freq: 'daily' });
  assert.equal(ISO(nextOccurrence(rec, D('2026-11-27', '14:30'))), '2026-11-28 14:30');
});

test('weekly same weekday when no byWeekday', () => {
  const rec = createRecurrence({ freq: 'weekly', interval: 1 });
  assert.equal(toISODate(nextOccurrence(rec, D('2026-11-27'))), '2026-12-04'); // Friday + 7
  assert.equal(toISODate(nextOccurrence(createRecurrence({ freq: 'weekly', interval: 2 }), D('2026-11-27'))), '2026-12-11');
});

test('weekly byWeekday picks next listed weekday', () => {
  // 2026-11-27 is Friday(5)
  const rec = createRecurrence({ freq: 'weekly', byWeekday: [0, 2] }); // Sun + Tue
  assert.equal(toISODate(nextOccurrence(rec, D('2026-11-27'))), '2026-11-29'); // Sunday
  const rec2 = createRecurrence({ freq: 'weekly', byWeekday: [1, 3] }); // Mon + Wed
  assert.equal(toISODate(nextOccurrence(rec2, D('2026-11-27'))), '2026-11-30'); // Monday
});

test('monthly same day', () => {
  const rec = createRecurrence({ freq: 'monthly' });
  assert.equal(toISODate(nextOccurrence(rec, D('2026-11-27'))), '2026-12-27');
  assert.equal(toISODate(nextOccurrence(rec, D('2026-11-27'), {})), '2026-12-27');
});

test('monthly clamps day to shorter months', () => {
  const rec = createRecurrence({ freq: 'monthly', byMonthDay: 31 });
  assert.equal(toISODate(nextOccurrence(rec, D('2026-01-31'))), '2026-02-28');
  assert.equal(toISODate(nextOccurrence(rec, D('2026-01-31'), {})), '2026-02-28');
  const rec30 = createRecurrence({ freq: 'monthly', byMonthDay: 30 });
  assert.equal(toISODate(nextOccurrence(rec30, D('2026-02-15'))), '2026-03-30');
});

test('monthly interval', () => {
  const rec = createRecurrence({ freq: 'monthly', interval: 3 });
  assert.equal(toISODate(nextOccurrence(rec, D('2026-11-27'))), '2027-02-27');
});

test('yearly', () => {
  const rec = createRecurrence({ freq: 'yearly' });
  assert.equal(toISODate(nextOccurrence(rec, D('2026-11-27'))), '2027-11-27');
  assert.equal(toISODate(nextOccurrence(rec, D('2024-02-29'))), '2025-02-28'); // leap clamp
});

test('endDate stops recurrence', () => {
  const rec = createRecurrence({ freq: 'daily', endDate: '2026-11-29' });
  assert.equal(toISODate(nextOccurrence(rec, D('2026-11-28'))), '2026-11-29');
  assert.equal(nextOccurrence(rec, D('2026-11-29')), null); // would be 11-30 > endDate
});

test('count stops recurrence', () => {
  const rec = createRecurrence({ freq: 'daily', count: 3 });
  // occurrenceIndex = number of the upcoming occurrence (1-based)
  assert.ok(nextOccurrence(rec, D('2026-11-27'), { occurrenceIndex: 2 }));
  assert.ok(nextOccurrence(rec, D('2026-11-28'), { occurrenceIndex: 3 }));
  assert.equal(nextOccurrence(rec, D('2026-11-29'), { occurrenceIndex: 4 }), null);
});

test('mode completion schedules from completion time', () => {
  const rec = createRecurrence({ freq: 'daily', interval: 1, mode: 'completion' });
  // completed late; next is relative to completion moment
  assert.equal(toISODate(nextOccurrence(rec, D('2026-11-27', '18:00'), { fromCompletion: true })), '2026-11-28');
});

test('createRecurrence normalizes', () => {
  const rec = createRecurrence({ freq: 'weekly', interval: 0, byWeekday: [5, 5, 99, -1, 1] });
  assert.equal(rec.interval, 1);
  assert.deepEqual(rec.byWeekday, [1, 5]);
  assert.equal(rec.mode, 'schedule');
});
