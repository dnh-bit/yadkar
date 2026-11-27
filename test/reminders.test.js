import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createTask } from '../src/core/model.js';
import { dueReminders, reminderMoment, snoozeReminder, markReminderFired, DEFAULT_GRACE_MINUTES } from '../src/core/reminders.js';

const NOW = new Date(2026, 10, 27, 12, 0, 0);

test('reminderMoment: offset kind', () => {
  const t = createTask({ title: 'x', dueAt: '2026-11-27T12:30', allDay: false, reminders: [{ kind: 'offset', offsetMinutes: 30 }] }, NOW);
  const m = reminderMoment(t, t.reminders[0]);
  assert.equal(m.getTime(), new Date(2026, 10, 27, 12, 0, 0).getTime());
});

test('reminderMoment: absolute kind', () => {
  const t = createTask({ title: 'x', dueAt: '2026-11-27T12:30', reminders: [{ kind: 'absolute', at: '2026-11-27T11:00' }] }, NOW);
  assert.equal(reminderMoment(t, t.reminders[0]).getHours(), 11);
});

test('dueReminders returns only due, unfired, unsnoozed, active reminders', () => {
  const base = { title: 'x', dueAt: '2026-11-27T12:00', allDay: false };
  const ready = createTask({ ...base, reminders: [{ kind: 'offset', offsetMinutes: 5 }] }, NOW); // moment 11:55
  const future = createTask({ ...base, title: 'y', dueAt: '2026-11-27T13:00', reminders: [{ kind: 'offset', offsetMinutes: 5 }] }, NOW);
  const fired = createTask({ ...base, title: 'z', reminders: [{ kind: 'offset', offsetMinutes: 5, firedAt: NOW.toISOString() }] }, NOW);
  const done = createTask({ ...base, title: 'd', status: 'done', reminders: [{ kind: 'offset', offsetMinutes: 5 }] }, NOW);
  const list = dueReminders([ready, future, fired, done], NOW);
  assert.equal(list.length, 1);
  assert.equal(list[0].task.title, 'x');
});

test('no doubles: after markReminderFired it is no longer due', () => {
  const t = createTask({ title: 'x', dueAt: '2026-11-27T12:00', allDay: false, reminders: [{ kind: 'offset', offsetMinutes: 0 }] }, NOW);
  const first = dueReminders([t], NOW);
  assert.equal(first.length, 1);
  const t2 = markReminderFired(t, first[0].reminder.id, NOW);
  assert.equal(dueReminders([t2], NOW).length, 0);
});

test('snooze defers reminder', () => {
  const t = createTask({ title: 'x', dueAt: '2026-11-27T12:00', allDay: false, reminders: [{ kind: 'offset', offsetMinutes: 0 }] }, NOW);
  const snoozed = snoozeReminder(t, t.reminders[0].id, 15, NOW); // until 12:15
  assert.equal(dueReminders([snoozed], NOW).length, 0); // not yet
  assert.equal(dueReminders([snoozed], new Date(2026, 10, 27, 12, 16)).length, 1); // after snooze
});

test('grace window: reminders slightly in the past still fire', () => {
  const t = createTask({ title: 'x', dueAt: '2026-11-27T11:58', allDay: false, reminders: [{ kind: 'offset', offsetMinutes: 0 }] }, NOW);
  // moment was 11:58, now 12:00 => 2 min ago, within grace
  assert.equal(dueReminders([t], NOW, DEFAULT_GRACE_MINUTES).length, 1);
  // far past => no
  assert.equal(dueReminders([t], new Date(2026, 10, 27, 13, 0)).length, 0);
});
