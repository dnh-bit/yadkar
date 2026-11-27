import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  createTask, validateTask, toggleComplete, setSubtaskDone,
  subtaskProgress, priorityRank, PRIORITIES, isOverdue, dueMoment,
  createSubtask, applyTaskPatch, PROJECT_INBOX,
} from '../src/core/model.js';

const NOW = new Date(2026, 10, 27, 12, 0, 0);

test('createTask applies safe defaults', () => {
  const t = createTask({ title: '  خرید نان  ' }, NOW);
  assert.equal(t.title, 'خرید نان');
  assert.equal(t.status, 'todo');
  assert.equal(t.priority, 'none');
  assert.equal(t.project, PROJECT_INBOX);
  assert.deepEqual(t.tags, []);
  assert.deepEqual(t.subtasks, []);
  assert.deepEqual(t.reminders, []);
  assert.equal(t.dueAt, null);
  assert.equal(t.allDay, true);
  assert.equal(t.completedAt, null);
  assert.equal(t.deletedAt, null);
  assert.ok(t.id);
  assert.equal(t.createdAt, NOW.toISOString());
  assert.equal(t.updatedAt, NOW.toISOString());
});

test('createTask normalizes fields', () => {
  const t = createTask({
    title: 'x', priority: 'weird', status: 'weird', tags: [' a ', 'a', '', 'ب'],
    project: ' کار ', dueAt: '2026-11-28T09:00', reminders: [{ kind: 'offset', offsetMinutes: -5 }],
  }, NOW);
  assert.equal(t.priority, 'none');
  assert.equal(t.status, 'todo');
  assert.deepEqual(t.tags, ['a', 'ب']);
  assert.equal(t.project, 'کار');
  assert.equal(t.reminders.length, 1);
  assert.ok(t.reminders[0].offsetMinutes === 5 || t.reminders[0].offsetMinutes === -5);
});

test('validateTask requires non-empty title', () => {
  assert.deepEqual(validateTask(createTask({ title: 'ok' }, NOW)).errors, []);
  const bad = validateTask(createTask({ title: '   ' }, NOW));
  assert.ok(bad.errors.length > 0);
  assert.ok(!bad.ok);
});

test('PRIORITIES order and rank', () => {
  assert.deepEqual(PRIORITIES, ['none', 'low', 'medium', 'high', 'urgent']);
  assert.ok(priorityRank('urgent') > priorityRank('high'));
  assert.ok(priorityRank('none') === 0);
});

test('toggleComplete marks done and stamps completedAt', () => {
  const t = createTask({ title: 'x' }, NOW);
  const r = toggleComplete(t, NOW);
  assert.equal(r.task.status, 'done');
  assert.equal(r.task.completedAt, NOW.toISOString());
  assert.equal(r.next, null);
  const back = toggleComplete(r.task, NOW);
  assert.equal(back.task.status, 'todo');
  assert.equal(back.task.completedAt, null);
});

test('toggleComplete on recurring task creates next occurrence', () => {
  const t = createTask({
    title: 'ورزش', dueAt: '2026-11-27T08:00', allDay: false,
    recurrence: { freq: 'daily', interval: 1 },
  }, NOW);
  const r = toggleComplete(t, NOW);
  assert.equal(r.task.status, 'done');
  assert.ok(r.next, 'expected next occurrence');
  assert.equal(r.next.status, 'todo');
  assert.equal(r.next.title, 'ورزش');
  assert.equal(r.next.dueAt.slice(0, 10), '2026-11-28');
  assert.equal(r.next.dueAt.slice(11, 16), '08:00'); // time preserved
  assert.notEqual(r.next.id, t.id);
});

test('recurring occurrence count is tracked', () => {
  const t = createTask({ title: 'x', dueAt: '2026-11-27T08:00', recurrence: { freq: 'daily', count: 2 } }, NOW);
  const r1 = toggleComplete(t, NOW);
  assert.ok(r1.next); // occurrence 2
  const r2 = toggleComplete(r1.next, NOW);
  assert.equal(r2.next, null); // would be occurrence 3 > count
});

test('subtasks', () => {
  const t = createTask({ title: 'x', subtasks: [{ title: 'a' }, { title: 'b', done: true }] }, NOW);
  assert.equal(t.subtasks.length, 2);
  assert.ok(t.subtasks[0].id);
  const p = subtaskProgress(t);
  assert.deepEqual(p, { done: 1, total: 2, ratio: 0.5 });
  const t2 = setSubtaskDone(t, t.subtasks[0].id, true, NOW);
  assert.equal(subtaskProgress(t2).done, 2);
  assert.notEqual(t2.updatedAt, undefined);
});

test('createSubtask', () => {
  const s = createSubtask('  قدم اول ');
  assert.equal(s.title, 'قدم اول');
  assert.equal(s.done, false);
});

test('applyTaskPatch updates updatedAt and ignores id/createdAt', () => {
  const t = createTask({ title: 'x' }, NOW);
  const later = new Date(NOW.getTime() + 10000);
  const t2 = applyTaskPatch(t, { title: 'y', id: 'hack', createdAt: 'hack' }, later);
  assert.equal(t2.title, 'y');
  assert.equal(t2.id, t.id);
  assert.equal(t2.createdAt, t.createdAt);
  assert.equal(t2.updatedAt, later.toISOString());
});

test('isOverdue: incomplete past-due tasks only', () => {
  const past = createTask({ title: 'x', dueAt: '2026-11-26T08:00' }, NOW);
  assert.ok(isOverdue(past, NOW));
  const future = createTask({ title: 'x', dueAt: '2026-11-28T08:00' }, NOW);
  assert.ok(!isOverdue(future, NOW));
  const done = toggleComplete(past, NOW).task;
  assert.ok(!isOverdue(done, NOW));
  const noDue = createTask({ title: 'x' }, NOW);
  assert.ok(!isOverdue(noDue, NOW));
});

test('isOverdue: all-day task is overdue only after the day ends', () => {
  const t = createTask({ title: 'x', dueAt: '2026-11-27', allDay: true }, NOW);
  assert.ok(!isOverdue(t, NOW)); // still today
  assert.ok(isOverdue(t, new Date(2026, 10, 28, 0, 1))); // next day
});

test('dueMoment for all-day returns end of day', () => {
  const t = createTask({ title: 'x', dueAt: '2026-11-27', allDay: true }, NOW);
  const m = dueMoment(t);
  assert.equal(m.getHours(), 23);
  assert.equal(m.getMinutes(), 59);
});
