/**
 * Task querying, filtering, sorting, search.
 */
import { normalizeFa } from './text.js';
import { isOverdue, dueMoment, priorityRank } from './model.js';
import { isSameDay, isToday, addDays, startOfDay, diffDays, toISODate } from './dates.js';

export const DUE_FILTERS = ['any', 'overdue', 'today', 'tomorrow', 'next7', 'next30', 'thisWeek', 'noDate', 'upcoming'];
export const SORTS = ['manual', 'due', 'created', 'updated', 'priority', 'title', 'project', 'completed'];

function matchesText(task, query) {
  const words = normalizeFa(query).split(' ').filter(Boolean);
  if (words.length === 0) return true;
  const haystack = normalizeFa([task.title, task.notes, task.project, ...(task.tags ?? [])].join(' '));
  return words.every((w) => haystack.includes(w));
}

function dueDay(task) {
  const m = dueMoment(task);
  return m ? startOfDay(m) : null;
}

function matchesDue(task, due, now) {
  if (!due || due === 'any') return true;
  const today = startOfDay(now);
  const day = dueDay(task);
  switch (due) {
    case 'noDate': return day == null;
    case 'overdue': return isOverdue(task, now);
    case 'today': return day != null && isSameDay(day, today) && task.status !== 'done';
    case 'tomorrow': return day != null && isSameDay(day, addDays(today, 1)) && task.status !== 'done';
    case 'next7': return day != null && !isOverdue(task, now) && diffDays(today, day) >= 0 && diffDays(today, day) <= 7 && task.status !== 'done';
    case 'next30': return day != null && !isOverdue(task, now) && diffDays(today, day) >= 0 && diffDays(today, day) <= 30 && task.status !== 'done';
    case 'upcoming': return day != null && !isOverdue(task, now) && day.getTime() > today.getTime() && task.status !== 'done';
    case 'thisWeek': {
      if (day == null || task.status === 'done') return false;
      const end = addDays(today, 7);
      return day.getTime() >= today.getTime() && day.getTime() <= end.getTime();
    }
    default: return true;
  }
}

export function queryTasks(tasks, criteria = {}, now = new Date()) {
  const {
    text = '', status = 'all', project = null, tags = null, anyTag = true,
    priority = null, due = 'any', pinned = null, includeDeleted = false, includeArchived = false,
  } = criteria;

  return tasks.filter((task) => {
    if (!includeDeleted && task.deletedAt) return false;
    if (!includeArchived && task.archivedAt) return false;
    if (!matchesText(task, text)) return false;
    if (status && status !== 'all') {
      if (status === 'active') { if (task.status === 'done') return false; }
      else if (status === 'done') { if (task.status !== 'done') return false; }
      else if (task.status !== status) return false;
    }
    if (project != null && task.project !== project) return false;
    if (tags && tags.length > 0) {
      const taskTags = (task.tags ?? []).map((t) => t.toLowerCase());
      const wanted = tags.map((t) => String(t).toLowerCase());
      const ok = anyTag ? wanted.some((w) => taskTags.includes(w)) : wanted.every((w) => taskTags.includes(w));
      if (!ok) return false;
    }
    if (priority && priority.length > 0 && !priority.includes(task.priority)) return false;
    if (pinned != null && Boolean(task.pinned) !== pinned) return false;
    if (!matchesDue(task, due, now)) return false;
    return true;
  });
}

export function sortTasks(tasks, sort = 'manual') {
  const list = [...tasks];
  const byTitle = (a, b) => a.title.localeCompare(b.title, 'fa');
  const time = (s) => (s ? new Date(s).getTime() : NaN);
  list.sort((a, b) => {
    switch (sort) {
      case 'due': {
        const da = dueMoment(a)?.getTime() ?? Infinity;
        const db = dueMoment(b)?.getTime() ?? Infinity;
        return da - db || byTitle(a, b);
      }
      case 'created': return time(b.createdAt) - time(a.createdAt);
      case 'updated': return time(b.updatedAt) - time(a.updatedAt);
      case 'completed': return (time(b.completedAt) || 0) - (time(a.completedAt) || 0);
      case 'priority': return priorityRank(b.priority) - priorityRank(a.priority) || byTitle(a, b);
      case 'title': return byTitle(a, b);
      case 'project': return a.project.localeCompare(b.project, 'fa') || byTitle(a, b);
      case 'manual':
      default: {
        if (a.pinned !== b.pinned) return a.pinned ? -1 : 1;
        return (a.order ?? 0) - (b.order ?? 0) || time(a.createdAt) - time(b.createdAt);
      }
    }
  });
  return list;
}

export function collectTags(tasks) {
  const set = new Set();
  for (const t of tasks) for (const tag of t.tags ?? []) set.add(tag);
  return [...set].sort((a, b) => a.localeCompare(b, 'fa'));
}

export function collectProjects(tasks) {
  const set = new Set();
  for (const t of tasks) if (t.project) set.add(t.project);
  return [...set].sort((a, b) => a.localeCompare(b, 'fa'));
}

export { toISODate };
