import { test } from 'node:test';
import assert from 'node:assert/strict';
import { queryTasks, sortTasks, collectTags, collectProjects } from '../src/core/filters.js';
import { createTask, toggleComplete } from '../src/core/model.js';

const NOW = new Date(2026, 10, 27, 12, 0, 0); // Friday
const mk = (o) => createTask(o, NOW);

const tasks = [
  mk({ title: 'خرید نان', project: 'خانه', tags: ['خرید'], priority: 'high', dueAt: '2026-11-27T18:00' }),
  mk({ title: 'گزارش کار', project: 'کار', tags: ['مهم'], priority: 'urgent', dueAt: '2026-11-28T10:00' }),
  mk({ title: 'تماس با مامان', project: 'خانواده', tags: ['تلفن'], dueAt: '2026-11-20T18:00' }), // overdue
  mk({ title: 'مطالعه کتاب', project: 'شخصی', notes: 'فصل دوم', dueAt: '2026-12-05' }),
  mk({ title: 'بدون مهلت', project: 'خانه' }),
];

test('empty criteria returns all active tasks', () => {
  assert.equal(queryTasks(tasks, {}, NOW).length, 5);
});

test('text search is Persian-normalized and matches title/notes/tags/project', () => {
  assert.equal(queryTasks(tasks, { text: 'نان' }, NOW).length, 1);
  assert.equal(queryTasks(tasks, { text: 'كار' }, NOW).length, 1); // Arabic kaf
  assert.equal(queryTasks(tasks, { text: 'فصل' }, NOW).length, 1); // notes
  assert.equal(queryTasks(tasks, { text: 'خانه' }, NOW).length, 2); // project
  assert.equal(queryTasks(tasks, { text: 'مهم' }, NOW).length, 1); // tag
  assert.equal(queryTasks(tasks, { text: 'نان گزارش' }, NOW).length, 0); // all words must match
  assert.equal(queryTasks(tasks, { text: '  ' }, NOW).length, 5);
});

test('filter by project', () => {
  assert.equal(queryTasks(tasks, { project: 'خانه' }, NOW).length, 2);
});

test('filter by tag (any)', () => {
  assert.equal(queryTasks(tasks, { tags: ['خرید', 'تلفن'] }, NOW).length, 2);
});

test('filter by priority', () => {
  assert.equal(queryTasks(tasks, { priority: ['urgent'] }, NOW).length, 1);
  assert.equal(queryTasks(tasks, { priority: ['high', 'urgent'] }, NOW).length, 2);
});

test('filter by status', () => {
  const done = toggleComplete(tasks[0], NOW).task;
  const list = [...tasks.slice(1), done];
  assert.equal(queryTasks(list, { status: 'done' }, NOW).length, 1);
  assert.equal(queryTasks(list, { status: 'active' }, NOW).length, 4);
  assert.equal(queryTasks(list, { status: 'todo' }, NOW).length, 4);
});

test('due filters', () => {
  assert.equal(queryTasks(tasks, { due: 'overdue' }, NOW).length, 1);
  assert.equal(queryTasks(tasks, { due: 'today' }, NOW).length, 1);
  assert.equal(queryTasks(tasks, { due: 'tomorrow' }, NOW).length, 1);
  assert.equal(queryTasks(tasks, { due: 'next7' }, NOW).length, 2); // today + tomorrow; overdue excluded
  assert.equal(queryTasks(tasks, { due: 'noDate' }, NOW).length, 1);
});

test('due today excludes done', () => {
  const doneToday = toggleComplete(tasks[0], NOW).task;
  const list = [doneToday, ...tasks.slice(1)];
  assert.equal(queryTasks(list, { due: 'today', status: 'active' }, NOW).length, 0);
});

test('sorting', () => {
  const sorted = sortTasks(tasks, 'priority');
  assert.equal(sorted[0].priority, 'urgent');
  const byTitle = sortTasks(tasks, 'title');
  assert.ok(byTitle[0].title.localeCompare(byTitle[1].title, 'fa') <= 0);
  const byDue = sortTasks(tasks, 'due');
  // no-due tasks go last
  assert.equal(byDue[byDue.length - 1].title, 'بدون مهلت');
  // pinned first in manual
  const pinned = sortTasks([...tasks, mk({ title: 'پین', pinned: true })], 'manual');
  assert.equal(pinned[0].title, 'پین');
});

test('collectTags unique sorted', () => {
  const tags = collectTags(tasks);
  assert.ok(tags.includes('خرید') && tags.includes('مهم'));
  assert.equal(new Set(tags).size, tags.length);
});

test('collectProjects unique', () => {
  const projects = collectProjects(tasks);
  assert.ok(projects.includes('خانه') && projects.includes('کار'));
  assert.equal(new Set(projects).size, projects.length);
});
