import { test } from 'node:test';
import assert from 'node:assert/strict';
import { computeStats } from '../src/core/stats.js';
import { createTask, toggleComplete } from '../src/core/model.js';

const NOW = new Date(2026, 10, 27, 12, 0, 0);

test('computeStats totals', () => {
  const a = createTask({ title: 'a', dueAt: '2026-11-26T08:00', priority: 'high', estimateMinutes: 30, tags: ['x'], project: 'P' }, NOW);
  const b = createTask({ title: 'b', dueAt: '2026-11-27T20:00', estimateMinutes: 15 }, NOW);
  const c = toggleComplete(createTask({ title: 'c', project: 'P' }, NOW), NOW).task; // completed now
  const s = computeStats([a, b, c], { now: NOW, rangeDays: 7 });
  assert.equal(s.total, 3);
  assert.equal(s.active, 2);
  assert.equal(s.done, 1);
  assert.equal(s.overdue, 1); // a is overdue
  assert.equal(s.dueToday, 1); // b
  assert.equal(s.completedInRange, 1);
  assert.equal(s.estimateMinutes, 45); // active only
  assert.ok(s.byPriority.high >= 1);
  assert.equal(s.byProject.P >= 1, true);
  assert.ok(s.byTag.x >= 1);
});

test('completedByDay buckets', () => {
  const mkDone = (title, completedAt) => ({ ...createTask({ title }, NOW), status: 'done', completedAt });
  const tasks = [
    mkDone('a', new Date(2026, 10, 27, 10).toISOString()),
    mkDone('b', new Date(2026, 10, 27, 14).toISOString()),
    mkDone('c', new Date(2026, 10, 26, 10).toISOString()),
    mkDone('d', new Date(2026, 10, 1, 10).toISOString()), // outside range
  ];
  const s = computeStats(tasks, { now: NOW, rangeDays: 7 });
  assert.equal(s.completedByDay['2026-11-27'], 2);
  assert.equal(s.completedByDay['2026-11-26'], 1);
  assert.equal(s.completedInRange, 3);
  assert.ok(!('2026-11-01' in s.completedByDay));
});

test('streak counts consecutive days with completions', () => {
  const mkDone = (d, h = 10) => ({ ...createTask({ title: 'x' }, NOW), status: 'done', completedAt: new Date(2026, 10, d, h).toISOString() });
  // completed today, yesterday, day before -> streak 3
  const s = computeStats([mkDone(27), mkDone(26), mkDone(25), mkDone(23)], { now: NOW, rangeDays: 30 });
  assert.equal(s.streak, 3);
  // nothing today but yesterday+day before -> streak 2
  const s2 = computeStats([mkDone(26), mkDone(25)], { now: NOW, rangeDays: 30 });
  assert.equal(s2.streak, 2);
  // gap breaks streak
  const s3 = computeStats([mkDone(27), mkDone(24)], { now: NOW, rangeDays: 30 });
  assert.equal(s3.streak, 1);
});

test('completionRate', () => {
  const done = { ...createTask({ title: 'x' }, NOW), status: 'done', completedAt: NOW.toISOString() };
  const active = createTask({ title: 'y' }, NOW);
  const s = computeStats([done, active], { now: NOW, rangeDays: 7 });
  assert.equal(s.completionRate, 0.5);
});
