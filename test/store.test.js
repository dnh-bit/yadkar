import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createStore, createMemoryAdapter, SCHEMA_VERSION } from '../src/core/store.js';

const NOW = new Date(2026, 10, 27, 12, 0, 0);

test('add/get/update/delete tasks persist via adapter', async () => {
  const adapter = createMemoryAdapter();
  const store = await createStore(adapter, { now: NOW });
  const t = store.addTask({ title: 'خرید نان' });
  assert.ok(t.id);
  assert.equal(store.getTasks().length, 1);
  assert.equal(adapter.saved.tasks.length, 1); // persisted

  store.updateTask(t.id, { title: 'خرید شیر' });
  assert.equal(store.getTask(t.id).title, 'خرید شیر');

  store.deleteTask(t.id); // trash
  assert.equal(store.getTasks().length, 0);
  assert.equal(store.getTasks({ includeDeleted: true }).length, 1);
  store.restoreTask(t.id);
  assert.equal(store.getTasks().length, 1);
});

test('completeTask on recurring task inserts next occurrence', async () => {
  const store = await createStore(createMemoryAdapter(), { now: NOW });
  const t = store.addTask({ title: 'ورزش', dueAt: '2026-11-27T08:00', allDay: false, recurrence: { freq: 'daily' } });
  store.completeTask(t.id);
  const tasks = store.getTasks();
  assert.equal(tasks.filter((x) => x.status === 'done').length, 1);
  assert.equal(tasks.filter((x) => x.status === 'todo').length, 1);
  assert.equal(store.getTasks().length, 2);
});

test('export / import roundtrip', async () => {
  const store = await createStore(createMemoryAdapter(), { now: NOW });
  store.addTask({ title: 'a', tags: ['x'], dueAt: '2026-12-01' });
  store.addTask({ title: 'b', project: 'کار' });
  const json = store.exportJSON();
  const restored = await createStore(createMemoryAdapter(), { now: NOW });
  restored.importJSON(json);
  assert.equal(restored.getTasks().length, 2);
  assert.ok(restored.getTasks().some((t) => t.title === 'a'));
});

test('import bare array and sanitize', async () => {
  const store = await createStore(createMemoryAdapter(), { now: NOW });
  store.importJSON(JSON.stringify([{ title: 'x', priority: 'WEIRD', tags: 'nope' }]));
  const t = store.getTasks()[0];
  assert.equal(t.priority, 'none');
  assert.deepEqual(t.tags, []);
});

test('import rejects invalid JSON', async () => {
  const store = await createStore(createMemoryAdapter(), { now: NOW });
  assert.throws(() => store.importJSON('{not json'));
});

test('merge import keeps existing', async () => {
  const store = await createStore(createMemoryAdapter(), { now: NOW });
  store.addTask({ title: 'keep' });
  const incoming = JSON.stringify({ schemaVersion: SCHEMA_VERSION, tasks: [{ id: 'zz', title: 'new' }] });
  store.importJSON(incoming, { merge: true });
  const titles = store.getTasks().map((t) => t.title);
  assert.ok(titles.includes('keep') && titles.includes('new'));
});

test('schema version present in export', async () => {
  const store = await createStore(createMemoryAdapter(), { now: NOW });
  assert.equal(JSON.parse(store.exportJSON()).schemaVersion, SCHEMA_VERSION);
});

test('projects registry', async () => {
  const store = await createStore(createMemoryAdapter(), { now: NOW });
  store.addProject('کار');
  store.addProject('کار'); // no dup
  assert.equal(store.getProjects().filter((p) => p === 'کار').length, 1);
  store.removeProject('کار');
  assert.ok(!store.getProjects().includes('کار'));
});

test('settings update', async () => {
  const store = await createStore(createMemoryAdapter(), { now: NOW });
  store.updateSettings({ lang: 'en', theme: 'dark' });
  assert.equal(store.getSettings().lang, 'en');
  assert.equal(store.getSettings().theme, 'dark');
});

test('empty trash', async () => {
  const store = await createStore(createMemoryAdapter(), { now: NOW });
  const t = store.addTask({ title: 'x' });
  store.deleteTask(t.id);
  store.emptyTrash();
  assert.equal(store.getTasks({ includeDeleted: true }).length, 0);
});
