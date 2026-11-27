/* یادکار Yadkar — app shell */
import { createStore } from './core/store.js';
import { createWebStorageAdapter } from './core/web-storage.js';
import { queryTasks, sortTasks, collectTags, collectProjects } from './core/filters.js';
import { createTask, dueMoment, subtaskProgress, isOverdue, applyTaskPatch, createSubtask } from './core/model.js';
import { parseQuickAdd } from './core/quickadd.js';
import { dueReminders, markReminderFired, snoozeReminder } from './core/reminders.js';
import { computeStats } from './core/stats.js';
import { t, localizeDigits, direction, weekdayNames } from './core/i18n.js';
import { escapeHtml } from './core/text.js';
import { icon, LOGO } from './core/icons.js';
import { hasNativeBridge, nativeNotify, nativeHasPermission, nativeRequestPermission } from './core/native-bridge.js';
import { APP_VERSION, UPDATE_CHECK_URL, UPDATE_CHECK_INTERVAL_MS, RELEASES_PAGE } from './core/config.js';
import { versionFromRelease, shouldUpdate } from './core/update-check.js';
import { monthGrid, toISODate, isSameDay, startOfDay, addDays, addMonths, diffDays } from './core/dates.js';
import { toJalaali, toGregorian, JALAALI_MONTH_NAMES_FA, JALAALI_MONTH_NAMES_EN, jalaaliMonthLength, isValidJalaaliDate } from './core/jalali.js';

const PRIORITIES = ['none', 'low', 'medium', 'high', 'urgent'];
const STATUSES = ['todo', 'doing', 'done'];

const appEl = document.getElementById('app');
const toastEl = document.getElementById('toast');

const state = {
  store: null,
  view: 'inbox',
  search: '',
  filterPriority: '',
  filterProject: '',
  filterTag: '',
  sort: 'manual',
  editingId: null,
  calMonth: startOfDay(new Date()),
  calMode: null, // jalali|gregorian override
  lastFired: new Set(),
  updateAvailable: null, // remote version string when newer
};

let lang = 'fa';
let theme = 'auto';

function L(key, vars) { return t(key, lang, vars); }
function digits(s) { return localizeDigits(String(s), lang); }
function now() { return new Date(); }

function settings() { return state.store.getSettings(); }

function overdueBadgeTopbar() {
  const n = activeTasks().filter((t) => isOverdue(t, now()) && t.status !== 'done').length;
  return n ? ` <span class="badge danger">${digits(n)}</span>` : '';
}

function mobileTabs() {
  const tabs = [['inbox','inbox'],['today','today'],['calendar','calendar'],['kanban','kanban'],['stats','stats']];
  return `<nav class="mobile-tabs">${tabs.map(([v, ic]) =>
    `<button class="${state.view === v ? 'active' : ''}" data-view="${v}">${icon(ic, 20)}<span>${L(v)}</span></button>`).join('')}</nav>`;
}

function overviewStrip() {
  const tasks = state.store.getTasks();
  const n = now();
  const overdue = tasks.filter((t) => isOverdue(t, n)).length;
  const today = tasks.filter((t) => { const m = dueMoment(t); return t.status !== 'done' && m && isSameDay(m, n); }).length;
  const done = tasks.filter((t) => t.status === 'done').length;
  return `<div class="stat-strip">
    <button class="strip ${state.view==='today' ? 'on' : ''}" data-view="today"><span class="sv">${digits(today)}</span><span class="sl">${L('today')}</span></button>
    <button class="strip ${state.view==='overdue' ? 'on danger' : ''}" data-view="overdue"><span class="sv">${digits(overdue)}</span><span class="sl">${L('overdue')}</span></button>
    <button class="strip" data-view="completed"><span class="sv">${digits(done)}</span><span class="sl">${L('completed')}</span></button>
  </div>`;
}

function applyTheme() {
  const th = theme === 'auto'
    ? (window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light')
    : theme;
  if (th === 'light') document.documentElement.dataset.theme = 'light';
  else delete document.documentElement.dataset.theme;
}
function applyLang() {
  document.documentElement.lang = lang;
  document.documentElement.dir = direction(lang);
}

let toastTimer = null;
function toast(msg, ms = 2200) {
  toastEl.textContent = msg;
  toastEl.classList.add('show');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => toastEl.classList.remove('show'), ms);
}

/* ---------- formatting ---------- */
function calSystem() { return state.calMode ?? settings().calendar ?? 'jalali'; }

function formatDateOnly(date) {
  if (calSystem() === 'jalali') {
    const j = toJalaali(date);
    const monthName = (lang === 'fa' ? JALAALI_MONTH_NAMES_FA : JALAALI_MONTH_NAMES_EN)[j.jm - 1];
    return lang === 'fa'
      ? `${digits(j.jd)} ${monthName} ${digits(j.jy)}`
      : `${monthName} ${j.jd}, ${j.jy}`;
  }
  return lang === 'fa'
    ? `${digits(date.getDate())}/${digits(date.getMonth() + 1)}/${digits(date.getFullYear())}`
    : date.toLocaleDateString('en-GB');
}

function formatDue(task) {
  const m = dueMoment(task);
  if (!m) return '';
  const day = startOfDay(m);
  const rel = diffDays(now(), day);
  let label;
  if (rel === 0) label = L('today');
  else if (rel === 1) label = L('tomorrowSection');
  else if (rel === -1) label = L('overdueSection');
  else label = formatDateOnly(day);
  if (!task.allDay) {
    const hh = String(m.getHours()).padStart(2, '0');
    const mm = String(m.getMinutes()).padStart(2, '0');
    label += ` ${digits(`${hh}:${mm}`)}`;
  }
  return label;
}

/* ---------- views data ---------- */
function activeTasks() { return state.store.getTasks(); }

function baseFiltered() {
  return queryTasks(activeTasks(), {
    text: state.search,
    priority: state.filterPriority ? [state.filterPriority] : null,
    project: state.filterProject || null,
    tags: state.filterTag ? [state.filterTag] : null,
    includeDeleted: state.view === 'trash',
    includeArchived: state.view === 'archived',
    status: 'all',
  }, now());
}

function tasksForView() {
  const nowD = now();
  const all = baseFiltered();
  switch (state.view) {
    case 'today': return all.filter((t) => { const m = dueMoment(t); return t.status !== 'done' && m && (isSameDay(m, nowD) || isOverdue(t, nowD)); });
    case 'overdue': return all.filter((t) => isOverdue(t, nowD));
    case 'upcoming': return all.filter((t) => { const m = dueMoment(t); return t.status !== 'done' && m && !isOverdue(t, nowD); });
    case 'next7': return all.filter((t) => { const m = dueMoment(t); return t.status !== 'done' && m && diffDays(startOfDay(nowD), startOfDay(m)) >= 0 && diffDays(startOfDay(nowD), startOfDay(m)) <= 7; });
    case 'completed': return all.filter((t) => t.status === 'done');
    case 'trash': return state.store.getTasks({ includeDeleted: true }).filter((t) => t.deletedAt);
    case 'archived': return state.store.getTasks({ includeArchived: true }).filter((t) => t.archivedAt);
    case 'kanban': return all;
    case 'projects': return all;
    case 'tags': return all;
    case 'inbox':
    default: return all.filter((t) => t.status !== 'done');
  }
}

/* ---------- rendering ---------- */
const ICONS = { inbox:'inbox', today:'today', upcoming:'upcoming', overdue:'overdue', next7:'next7', calendar:'calendar', kanban:'kanban', projects:'projects', tags:'tags', completed:'completed', trash:'trash', stats:'stats', archived:'archived' };
const NAV = ['inbox', 'today', 'upcoming', 'overdue', 'next7', 'calendar', 'kanban', 'projects', 'tags', 'completed', 'stats', 'archived', 'trash'];

function renderNav() {
  const active = activeTasks();
  const overdueCount = active.filter((t) => isOverdue(t, now()) && t.status !== 'done').length;
  return NAV.map((v) => {
    const badge = v === 'overdue' && overdueCount ? `<span class="badge">${digits(overdueCount)}</span>` : '';
    return `<button class="nav-item ${state.view === v ? 'active' : ''}" data-view="${v}">${icon(ICONS[v] ?? 'circle', 20)} <span>${L(v)}</span>${badge}</button>`;
  }).join('');
}

function renderTask(task, { trash = false } = {}) {
  const done = task.status === 'done';
  const m = dueMoment(task);
  const overdue = isOverdue(task, now());
  const todayDue = m && isSameDay(m, now()) && !done;
  const prog = subtaskProgress(task);
  const prio = `<span class="prio prio-${task.priority}" title="${escapeHtml(L('prio_' + task.priority))}"></span>`;
  const tags = (task.tags ?? []).map((tg) => `<span class="chip tag">#${escapeHtml(tg)}</span>`).join('');
  const project = task.project ? `<span class="chip">${icon('projects',13)} ${escapeHtml(task.project)}</span>` : '';
  const due = m ? `<span class="due ${overdue ? 'overdue' : todayDue ? 'today' : ''}">${icon('clock',14)} ${escapeHtml(formatDue(task))}</span>` : '';
  const recur = task.recurrence ? `<span class="chip">${icon('repeat',13)} ${L(task.recurrence.freq)}</span>` : '';
  const rem = (task.reminders ?? []).length ? `<span class="chip">${icon('bell',13)} ${digits(task.reminders.length)}</span>` : '';
  const sub = prog.total ? `<span class="chip">${icon('check',13)} ${digits(prog.done)}/${digits(prog.total)}</span>` : '';
  const est = task.estimateMinutes ? `<span class="chip">${icon('clock',13)} ${digits(task.estimateMinutes)}${L('minutes')}</span>` : '';
  return `<div class="task ${done ? 'done' : ''} ${task.pinned ? 'pinned' : ''}" data-id="${task.id}">
    <button class="check ${done ? 'on' : ''}" data-action="toggle" data-id="${task.id}" aria-label="toggle">${done ? '✓' : ''}</button>
    <div class="task-body" data-action="edit" data-id="${task.id}">
      <div class="task-title">${task.pinned ? icon('pin',14)+' ' : ''}${escapeHtml(task.title)} ${prio}</div>
      ${task.notes ? `<div class="task-meta">${escapeHtml(task.notes.slice(0, 120))}</div>` : ''}
      <div class="task-meta">${project}${due}${recur}${rem}${sub}${est}${tags}</div>
      ${prog.total ? `<div class="bar"><span style="width:${Math.round(prog.ratio * 100)}%"></span></div>` : ''}
    </div>
    <div class="task-actions">
      <button class="icon-btn sm" data-action="pin" data-id="${task.id}" title="${L('pin')}">${icon('pin',16)}</button>
      ${trash
        ? `<button class="btn sm" data-action="restore" data-id="${task.id}">${icon('restore',15)} ${L('restore')}</button>
           <button class="btn sm danger" data-action="purge" data-id="${task.id}">${icon('trash',15)} ${L('delete')}</button>`
        : `<button class="icon-btn sm" data-action="delete" data-id="${task.id}" title="${L('delete')}">${icon('trash',16)}</button>`}
    </div>
  </div>`;
}

function renderList(list) {
  const sorted = sortTasks(list, state.sort);
  if (sorted.length === 0) return `<div class="empty">${L('noTasks')}</div>`;
  return sorted.map((t) => renderTask(t, { trash: state.view === 'trash' })).join('');
}

function renderFilters() {
  const projects = collectProjects(activeTasks());
  const tags = collectTags(activeTasks());
  const sortOpts = [['manual', 'sortManual'], ['due', 'sortDue'], ['priority', 'sortPriority'], ['created', 'sortCreated'], ['title', 'sortTitle'], ['project', 'sortProject']];
  return `<div class="filters">
    <input type="search" id="search" placeholder="${L('search')}" value="${escapeHtml(state.search)}" />
    <select id="filterPriority"><option value="">${L('filterPriority')}: ${L('all')}</option>${PRIORITIES.map((p) => `<option value="${p}" ${state.filterPriority === p ? 'selected' : ''}>${L('prio_' + p)}</option>`).join('')}</select>
    <select id="filterProject"><option value="">${L('filterProject')}: ${L('all')}</option>${projects.map((p) => `<option value="${escapeHtml(p)}" ${state.filterProject === p ? 'selected' : ''}>${escapeHtml(p)}</option>`).join('')}</select>
    <select id="filterTag"><option value="">${L('filterTag')}: ${L('all')}</option>${tags.map((tg) => `<option value="${escapeHtml(tg)}" ${state.filterTag === tg ? 'selected' : ''}>#${escapeHtml(tg)}</option>`).join('')}</select>
    <select id="sort">${sortOpts.map(([v, k]) => `<option value="${v}" ${state.sort === v ? 'selected' : ''}>${L('sort')}: ${L(k)}</option>`).join('')}</select>
  </div>`;
}

function renderCalendar() {
  const sys = calSystem();
  const month = state.calMonth;
  const firstDay = settings().firstDayOfWeek ?? 6;
  // Build a Gregorian month grid; if Jalali, build on Jalali month boundaries.
  let cells;
  let title;
  if (sys === 'jalali') {
    const j = toJalaali(month);
    const len = jalaaliMonthLength(j.jy, j.jm);
    const firstG = toGregorian(j.jy, j.jm, 1);
    const firstDate = new Date(firstG.gy, firstG.gm - 1, firstG.gd);
    const lastG = toGregorian(j.jy, j.jm, len);
    const lastDate = new Date(lastG.gy, lastG.gm - 1, lastG.gd);
    // grid start aligned to week
    const startShift = (firstDate.getDay() - firstDay + 7) % 7;
    const gridStart = addDays(firstDate, -startShift);
    const total = Math.ceil(((lastDate - gridStart) / 86400000 + 1) / 7) * 7;
    cells = [];
    for (let i = 0; i < total; i++) {
      const d = addDays(gridStart, i);
      const dj = toJalaali(d);
      cells.push({ date: d, inMonth: dj.jy === j.jy && dj.jm === j.jm });
    }
    title = `${(lang === 'fa' ? JALAALI_MONTH_NAMES_FA : JALAALI_MONTH_NAMES_EN)[j.jm - 1]} ${digits(j.jy)}`;
  } else {
    cells = monthGrid(month.getFullYear(), month.getMonth(), firstDay);
    title = month.toLocaleDateString(lang === 'fa' ? 'fa-IR' : 'en-US', { month: 'long', year: 'numeric' });
  }

  const tasksByDay = {};
  for (const tk of baseFiltered()) {
    const m = dueMoment(tk);
    if (!m || tk.status === 'done') continue;
    const key = toISODate(startOfDay(m));
    (tasksByDay[key] ??= []).push(tk);
  }

  const dows = weekdayNames(lang, firstDay).map((n) => `<div class="cal-dow">${n}</div>`).join('');
  const grid = cells.map((c) => {
    const key = toISODate(c.date);
    const isToday = isSameDay(c.date, now());
    const items = (tasksByDay[key] ?? []).slice(0, 3).map((tk) => `<span class="cal-dot" data-action="edit" data-id="${tk.id}">${escapeHtml(tk.title)}</span>`).join('');
    const more = (tasksByDay[key]?.length ?? 0) > 3 ? `<span class="cal-dot">+${digits((tasksByDay[key].length) - 3)}</span>` : '';
    return `<div class="cal-cell ${c.inMonth ? '' : 'out'} ${isToday ? 'today' : ''}" data-action="addOnDay" data-day="${key}">
      <div class="dnum">${digits(sys === 'jalali' ? toJalaali(c.date).jd : c.date.getDate())}</div>${items}${more}</div>`;
  }).join('');

  return `<div class="cal">
    <div class="cal-head">
      <button class="icon-btn" data-action="calPrev">‹</button>
      <strong>${title}</strong>
      <div><button class="btn sm" data-action="calToday">${L('today')}</button>
      <button class="icon-btn" data-action="calNext">›</button></div>
    </div>
    <div class="cal-grid">${dows}${grid}</div>
  </div>`;
}

function renderKanban() {
  const list = baseFiltered().filter((t) => !t.deletedAt);
  const cols = STATUSES.map((st) => {
    const items = list.filter((t) => t.status === st).map((tk) => `${renderTask(tk)}
      <div class="task-actions" style="margin:-4px 0 8px">
        ${st !== 'todo' ? `<button class="btn sm" data-action="setStatus" data-status="todo" data-id="${tk.id}">← ${L('status_todo')}</button>` : ''}
        ${st !== 'doing' ? `<button class="btn sm" data-action="setStatus" data-status="doing" data-id="${tk.id}">${L('status_doing')}</button>` : ''}
        ${st !== 'done' ? `<button class="btn sm" data-action="setStatus" data-status="done" data-id="${tk.id}">${L('status_done')} →</button>` : ''}
      </div>`).join('');
    return `<div class="kanban-col"><h3>${L('status_' + st)} <span class="chip">${digits(list.filter((t) => t.status === st).length)}</span></h3>${items || `<div class="empty">${L('noTasks')}</div>`}</div>`;
  }).join('');
  return `<div class="kanban">${cols}</div>`;
}

function renderProjects() {
  const projects = collectProjects(activeTasks());
  const registered = settings ? state.store.getProjects() : [];
  const all = [...new Set([...registered, ...projects])];
  const counts = activeTasks().reduce((acc, tk) => { acc[tk.project] = (acc[tk.project] ?? 0) + 1; return acc; }, {});
  const rows = all.length === 0 ? `<div class="empty">${L('noTasks')}</div>`
    : all.map((p) => `<div class="task"><div class="task-body" data-action="filterProject" data-project="${escapeHtml(p)}"><div class="task-title">📁 ${escapeHtml(p)}</div><div class="task-meta">${digits(counts[p] ?? 0)} ${L('activeCount')}</div></div>
      <button class="btn sm" data-action="filterProject" data-project="${escapeHtml(p)}">${L('all')}</button></div>`).join('');
  return `<div class="quickadd"><input id="newProject" placeholder="${L('projectName')}" /><button class="btn primary" data-action="addProject">+ ${L('addTask').split(' ')[0]}</button></div>${rows}`;
}

function renderTags() {
  const tags = collectTags(activeTasks());
  const counts = {};
  for (const tk of activeTasks()) for (const tg of tk.tags ?? []) counts[tg] = (counts[tg] ?? 0) + 1;
  if (tags.length === 0) return `<div class="empty">${L('noTasks')}</div>`;
  return tags.map((tg) => `<div class="task"><div class="task-body" data-action="filterTag" data-tag="${escapeHtml(tg)}"><div class="task-title">#${escapeHtml(tg)}</div><div class="task-meta">${digits(counts[tg])} ${L('activeCount')}</div></div></div>`).join('');
}

function renderStats() {
  const tasks = state.store.getTasks();
  const s = computeStats(tasks, { now: now(), rangeDays: 7 });
  const mins = s.estimateMinutes;
  const timeLabel = mins >= 60 ? `${digits(Math.floor(mins / 60))}${L('hours')} ${digits(mins % 60)}${L('minutes')}` : `${digits(mins)}${L('minutes')}`;
  const days = [];
  for (let i = 6; i >= 0; i--) { const d = toISODate(addDays(startOfDay(now()), -i)); days.push(d); }
  const maxC = Math.max(1, ...days.map((d) => s.completedByDay[d] ?? 0));
  const heat = days.map((d) => { const c = s.completedByDay[d] ?? 0; const a = c / maxC; return `<div class="cell" title="${d}: ${digits(c)}" style="background: color-mix(in srgb, var(--accent) ${Math.round(a * 100)}%, var(--border))"></div>`; }).join('');
  const projRows = Object.entries(s.byProject).sort((a, b) => b[1] - a[1]).slice(0, 8).map(([k, v]) => `<div>${escapeHtml(k)}: <b>${digits(v)}</b></div>`).join('');
  return `<div class="stat-grid">
    <div class="stat"><div class="num">${digits(s.active)}</div><div class="lbl">${L('activeCount')}</div></div>
    <div class="stat"><div class="num">${digits(s.overdue)}</div><div class="lbl">${L('overdueCount')}</div></div>
    <div class="stat"><div class="num">${digits(s.dueToday)}</div><div class="lbl">${L('dueTodayCount')}</div></div>
    <div class="stat"><div class="num">${digits(s.completedInRange)}</div><div class="lbl">${L('completedInRange')}</div></div>
    <div class="stat"><div class="num">${digits(s.streak)}</div><div class="lbl">${L('streak')}</div></div>
    <div class="stat"><div class="num">${digits(Math.round(s.completionRate * 100))}%</div><div class="lbl">${L('completionRate')}</div></div>
    <div class="stat"><div class="num">${timeLabel}</div><div class="lbl">${L('estimateTotal')}</div></div>
    <div class="stat"><div class="num">${digits(s.done)}</div><div class="lbl">${L('completed')}</div></div>
  </div>
  <div class="section-title">${L('completedInRange')}</div><div class="heat">${heat}</div>
  <div class="section-title">${L('projects')}</div>${projRows || `<div class="empty">—</div>`}`;
}

function renderTrash() { return renderList(state.store.getTasks({ includeDeleted: true }).filter((t) => t.deletedAt)); }

/* ---------- editor modal ---------- */
function renderEditor() {
  const id = state.editingId;
  const task = id ? state.store.getTask(id) : null;
  const editing = !!task;
  const dueDate = task?.dueAt ? task.dueAt.slice(0, 10) : '';
  const dueTime = task?.dueAt && !task.allDay ? task.dueAt.slice(11, 16) : '';
  const rec = task?.recurrence;
  const prio = task?.priority ?? 'none';
  const remOffsets = [0, 5, 15, 30, 60, 1440];
  const remLabels = { 0: 'remindAtTime', 5: 'remind5', 15: 'remind15', 30: 'remind30', 60: 'remind60', 1440: 'remind1440' };
  const selectedReminders = new Set((task?.reminders ?? []).filter((r) => r.kind === 'offset').map((r) => r.offsetMinutes));

  return `<div class="overlay" data-action="closeOverlay"><div class="modal" data-stop>
    <h2>${editing ? L('edit') : L('newTask')}</h2>
    <div class="field"><label>${L('title')}</label><input id="fTitle" value="${escapeHtml(task?.title ?? '')}" placeholder="${L('title')}" /></div>
    <div class="field"><label>${L('notes')}</label><textarea id="fNotes">${escapeHtml(task?.notes ?? '')}</textarea></div>
    <div class="row">
      <div class="field"><label>${L('dueDate')}</label><input type="date" id="fDueDate" value="${dueDate}" /></div>
      <div class="field"><label>${L('dueTime')}</label><input type="time" id="fDueTime" value="${dueTime}" ${task?.allDay === false ? '' : ''} /></div>
    </div>
    <label class="field" style="display:flex;gap:8px;align-items:center"><input type="checkbox" id="fAllDay" ${!dueTime ? 'checked' : ''} style="width:auto" /> ${L('allDay')}</label>
    <div class="row">
      <div class="field"><label>${L('priority')}</label><select id="fPriority">${PRIORITIES.map((p) => `<option value="${p}" ${prio === p ? 'selected' : ''}>${L('prio_' + p)}</option>`).join('')}</select></div>
      <div class="field"><label>${L('project')}</label><input id="fProject" list="projectsList" value="${escapeHtml(task?.project ?? '')}" /><datalist id="projectsList">${collectProjects(activeTasks()).map((p) => `<option value="${escapeHtml(p)}">`).join('')}</datalist></div>
    </div>
    <div class="field"><label>${L('tagList')}</label><input id="fTags" value="${escapeHtml((task?.tags ?? []).join(', '))}" /></div>
    <div class="row">
      <div class="field"><label>${L('recurrence')}</label><select id="fRecur">
        <option value="">${L('noRecurrence')}</option>
        ${['daily', 'weekly', 'monthly', 'yearly'].map((f) => `<option value="${f}" ${rec?.freq === f ? 'selected' : ''}>${L(f)}</option>`).join('')}
      </select></div>
      <div class="field"><label>${L('everyN')}</label><input type="number" min="1" id="fRecurInterval" value="${rec?.interval ?? 1}" /></div>
      <div class="field"><label>${L('estimateMinutes')}</label><input type="number" min="0" id="fEstimate" value="${task?.estimateMinutes ?? ''}" /></div>
    </div>
    <div class="field"><label>${L('reminders')}</label>
      <div class="row">${remOffsets.map((o) => `<label style="display:flex;gap:6px;align-items:center;flex:1 1 130px"><input type="checkbox" class="remChk" value="${o}" ${selectedReminders.has(o) ? 'checked' : ''} style="width:auto" /> ${L(remLabels[o])}</label>`).join('')}</div>
    </div>
    <div class="field"><label>${L('subtasks')}</label>
      <div id="subtasks">${(task?.subtasks ?? []).map((s) => `<div class="subtask" data-sid="${s.id}"><input type="checkbox" class="sdone" ${s.done ? 'checked' : ''} style="width:auto" /><input type="text" class="stitle" value="${escapeHtml(s.title)}" /><button class="btn sm danger" data-action="delSub" data-sid="${s.id}">×</button></div>`).join('')}</div>
      <div class="row"><input id="newSub" placeholder="${L('addSubtask')}" /><button class="btn sm" data-action="addSub">+</button></div>
    </div>
    <div class="modal-actions">
      ${editing ? `<button class="btn danger" data-action="deleteTask" data-id="${task.id}">${L('delete')}</button>` : ''}
      <button class="btn" data-action="closeEditor">${L('cancel')}</button>
      <button class="btn primary" data-action="saveTask">${L('save')}</button>
    </div>
  </div></div>`;
}

/* ---------- render root ---------- */
function render() {
  const title = L(state.view);
  const main = (() => {
    switch (state.view) {
      case 'calendar': return renderCalendar();
      case 'kanban': return renderKanban();
      case 'projects': return renderProjects();
      case 'tags': return renderTags();
      case 'stats': return renderStats();
      case 'trash': return `<div class="modal-actions"><button class="btn danger" data-action="emptyTrash">${L('emptyTrash')}</button></div>${renderTrash()}`;
      default: return renderList(tasksForView());
    }
  })();
  const showFilters = !['stats', 'projects', 'tags', 'trash'].includes(state.view);
  const showStrip = ['inbox','today','upcoming','overdue','next7'].includes(state.view);
  appEl.innerHTML = `<div class="app">
    <nav class="sidebar">
      <div class="brand"><div class="logo">${LOGO}</div><span>${L('appName')}</span></div>
      ${renderNav()}
      <div class="sidebar-foot">
        <button class="nav-item" data-action="toggleLang">${icon('globe',18)} <span>${lang === 'fa' ? 'English' : 'فارسی'}</span></button>
        <button class="nav-item" data-action="toggleTheme">${icon(theme === 'dark' ? 'sun' : 'moon',18)} <span>${theme === 'dark' ? L('themeLight') : L('themeDark')}</span></button>
        <button class="nav-item" data-action="toggleCal">${icon('calendarCheck',18)} <span>${calSystem() === 'jalali' ? L('calGregorian') : L('calJalali')}</span></button>
        <button class="nav-item" data-action="checkUpdates">${icon('restore',18)} <span>v${APP_VERSION}${state.updateAvailable ? ' → ' + L('updateAvailable') : ''}</span></button>
      </div>
    </nav>
    <main class="main">
      <div class="topbar">
        <h1>${icon(ICONS[state.view] ?? 'circle', 22)} <span>${title}</span>${overdueBadgeTopbar()}</h1>
        <button class="icon-btn" data-action="exportData" title="${L('exportData')}">${icon('download',18)}</button>
        <label class="icon-btn" style="cursor:pointer" title="${L('importData')}">${icon('upload',18)}<input type="file" id="importFile" accept="application/json" hidden /></label>
        <button class="btn primary" data-action="newTask">${icon('plus',18)} ${L('addTask')}</button>
      </div>
      <div class="quickadd">
        <input id="quickadd" placeholder="${L('quickAddPlaceholder')}" autocomplete="off" />
        <button class="btn primary" data-action="quickAdd" title="${L('addTask')}">${icon('plus',18)}</button>
      </div>
      ${showStrip ? overviewStrip() : ''}
      ${showFilters ? renderFilters() : ''}
      <div id="content">${main}</div>
    </main>
  </div>
  ${state.editingId !== null ? renderEditor() : ''}
  ${mobileTabs()}`;
}

/* ---------- actions ---------- */
function persistRender() { render(); }

async function quickAdd() {
  const input = document.getElementById('quickadd');
  const text = input?.value?.trim();
  if (!text) return;
  const parsed = parseQuickAdd(text, now());
  if (!parsed.title) { toast(L('title')); return; }
  state.store.addTask({
    title: parsed.title,
    dueAt: parsed.dueAt,
    allDay: parsed.allDay,
    priority: parsed.priority,
    tags: parsed.tags,
    project: parsed.project ?? undefined,
    recurrence: parsed.recurrence ?? null,
    reminders: parsed.reminders.map((r) => ({ kind: r.kind, offsetMinutes: r.offsetMinutes, at: r.at ?? null })),
  });
  if (parsed.project) state.store.addProject(parsed.project);
  input.value = '';
  render();
}

function openEditor(id) { state.editingId = id ?? ''; render(); setTimeout(() => document.getElementById('fTitle')?.focus(), 0); }
function closeEditor() { state.editingId = null; render(); }

function saveTask() {
  const g = (id) => document.getElementById(id);
  const title = g('fTitle').value.trim();
  if (!title) { toast(L('title')); return; }
  const dueDate = g('fDueDate').value;
  const dueTime = g('fDueTime').value;
  const allDay = g('fAllDay').checked;
  const dueAt = dueDate ? `${dueDate}T${allDay ? '00:00' : (dueTime || '00:00')}:00` : null;
  const recurFreq = g('fRecur').value;
  const recurrence = recurFreq ? { freq: recurFreq, interval: Math.max(1, Number(g('fRecurInterval').value) || 1) } : null;
  const reminders = [...document.querySelectorAll('.remChk')].filter((c) => c.checked).map((c) => ({ kind: 'offset', offsetMinutes: Number(c.value) }));
  const subtasks = [...document.querySelectorAll('#subtasks .subtask')].map((row, i) => ({
    id: row.dataset.sid, title: row.querySelector('.stitle').value.trim(), done: row.querySelector('.sdone').checked, order: i,
  })).filter((s) => s.title);
  const patch = {
    title, notes: g('fNotes').value, dueAt, allDay, priority: g('fPriority').value,
    project: g('fProject').value.trim() || undefined, tags: g('fTags').value.split(',').map((s) => s.trim()).filter(Boolean),
    recurrence, reminders, subtasks, estimateMinutes: g('fEstimate').value === '' ? null : Math.max(0, Number(g('fEstimate').value) || 0),
  };
  const id = state.editingId;
  if (id) state.store.updateTask(id, patch);
  else state.store.addTask(patch);
  if (patch.project) state.store.addProject(patch.project);
  closeEditor();
}

/* ---------- reminders engine ---------- */
let notifyPermissionAsked = false;
async function checkReminders() {
  if (!state.store) return;
  const s = settings();
  if (!s.notificationsEnabled) return;
  const list = dueReminders(state.store.getTasks(), now());
  for (const { task, reminder, moment } of list) {
    const key = `${task.id}:${reminder.id}:${moment.getTime()}`;
    if (state.lastFired.has(key)) continue;
    state.lastFired.add(key);
    // persist fired state to avoid doubles across reloads; never arm repeating
    const current = state.store.getTask(task.id);
    if (!current) continue;
    const updated = markReminderFired(current, reminder.id, now());
    state.store.updateTask(task.id, { reminders: updated.reminders });
    notifyReminder(task);
  }
}

function notifyReminder(task) {
  const title = L('notificationTitle');
  const body = task.title + (task.dueAt ? ` — ${formatDue(task)}` : '');
  toast(task.title, 3000);
  // 1) Native Android bridge (WebView shell) — real system notifications
  if (hasNativeBridge()) {
    nativeNotify(task.id, title, body);
    return;
  }
  // 2) Browser Web Notification (PWA)
  try {
    if ('Notification' in window && Notification.permission === 'granted') {
      const n = new Notification(title, { body, tag: `yadkar-${task.id}`, lang, silent: !settings().soundEnabled });
      n.onclick = () => { window.focus(); openEditor(task.id); n.close(); };
    }
  } catch { /* ignore */ }
}

async function requestNotificationPermission() {
  if (hasNativeBridge()) { if (!nativeHasPermission()) nativeRequestPermission(); return; }
  if (!('Notification' in window)) return;
  if (Notification.permission === 'default' && !notifyPermissionAsked) {
    notifyPermissionAsked = true;
    try { await Notification.requestPermission(); } catch { /* ignore */ }
  }
}

/* ---------- events ---------- */
document.addEventListener('click', async (e) => {
  const el = e.target.closest('[data-action]');
  if (!el) return;
  const action = el.dataset.action;
  const id = el.dataset.id;
  if (el.dataset.stop || action === 'closeOverlay') {
    if (action === 'closeOverlay' && !e.target.closest('[data-stop]')) closeEditor();
    return;
  }
  switch (action) {
    case 'quickAdd': quickAdd(); break;
    case 'newTask': openEditor(''); break;
    case 'closeEditor': closeEditor(); break;
    case 'saveTask': saveTask(); break;
    case 'edit': openEditor(id); break;
    case 'toggle': state.store.completeTask(id); render(); break;
    case 'setStatus': state.store.updateTask(id, { status: el.dataset.status }); render(); break;
    case 'pin': { const tk = state.store.getTask(id); state.store.updateTask(id, { pinned: !tk.pinned }); render(); break; }
    case 'delete': state.store.deleteTask(id); toast(L('undo'), 1800); render(); break;
    case 'deleteTask': state.store.deleteTask(id); closeEditor(); break;
    case 'restore': state.store.restoreTask(id); render(); break;
    case 'purge': if (confirm(L('confirmDeleteForever'))) { state.store.purgeTask(id); render(); } break;
    case 'emptyTrash': if (confirm(L('confirmEmptyTrash'))) { state.store.emptyTrash(); render(); } break;
    case 'filterProject': state.filterProject = el.dataset.project; state.view = 'inbox'; render(); break;
    case 'filterTag': state.filterTag = el.dataset.tag; state.view = 'inbox'; render(); break;
    case 'addProject': { const inp = document.getElementById('newProject'); if (inp.value.trim()) { state.store.addProject(inp.value.trim()); render(); } break; }
    case 'toggleLang': lang = lang === 'fa' ? 'en' : 'fa'; state.store.updateSettings({ lang }); applyLang(); render(); break;
    case 'toggleTheme': theme = theme === 'dark' ? 'light' : 'dark'; state.store.updateSettings({ theme }); applyTheme(); render(); break;
    case 'toggleCal': state.calMode = calSystem() === 'jalali' ? 'gregorian' : 'jalali'; render(); break;
    case 'checkUpdates': if (state.updateAvailable) { window.open(RELEASES_PAGE, '_blank'); } else { checkForUpdates(true); } break;
    case 'exportData': exportData(); break;
    case 'addOnDay': openEditor(''); setTimeout(() => { const d = document.getElementById('fDueDate'); if (d) d.value = el.dataset.day; }, 0); break;
    case 'calPrev': shiftCalendar(-1); break;
    case 'calNext': shiftCalendar(1); break;
    case 'calToday': state.calMonth = startOfDay(new Date()); render(); break;
    case 'addSub': { const inp = document.getElementById('newSub'); if (inp.value.trim()) { addSubtaskRow(inp.value.trim()); inp.value = ''; } break; }
    case 'delSub': el.closest('.subtask')?.remove(); break;
    default: break;
  }
});

document.addEventListener('click', (e) => {
  const nav = e.target.closest('[data-view]');
  if (!nav) return;
  state.view = nav.dataset.view;
  render();
});

document.addEventListener('input', (e) => {
  if (e.target.id === 'search') { state.search = e.target.value; render(); restoreFocus('search'); }
});
document.addEventListener('change', (e) => {
  if (e.target.id === 'filterPriority') { state.filterPriority = e.target.value; render(); }
  if (e.target.id === 'filterProject') { state.filterProject = e.target.value; render(); }
  if (e.target.id === 'filterTag') { state.filterTag = e.target.value; render(); }
  if (e.target.id === 'sort') { state.sort = e.target.value; render(); }
  if (e.target.id === 'importFile') { importData(e.target.files?.[0]); }
});
document.addEventListener('keydown', (e) => {
  if (e.target.matches('input,textarea,select')) { if (e.key === 'Escape') e.target.blur(); return; }
  if (e.key === 'n') openEditor('');
  if (e.key === '/') { e.preventDefault(); document.getElementById('quickadd')?.focus(); }
  if (e.key === 'Escape' && state.editingId !== null) closeEditor();
});
document.addEventListener('keydown', (e) => {
  if (e.key === 'Enter' && e.target.id === 'quickadd') quickAdd();
});

function restoreFocus(id) { const el = document.getElementById(id); if (el) { el.focus(); const v = el.value; el.value = ''; el.value = v; } }

function addSubtaskRow(title) {
  const wrap = document.getElementById('subtasks');
  const s = createSubtask(title);
  const div = document.createElement('div');
  div.className = 'subtask'; div.dataset.sid = s.id;
  div.innerHTML = `<input type="checkbox" class="sdone" style="width:auto" /><input type="text" class="stitle" value="${escapeHtml(title)}" /><button class="btn sm danger" data-action="delSub" data-sid="${s.id}">×</button>`;
  wrap.appendChild(div);
}

function shiftCalendar(dir) {
  if (calSystem() === 'jalali') {
    const j = toJalaali(state.calMonth);
    let jy = j.jy; let jm = j.jm + dir;
    if (jm < 1) { jm = 12; jy -= 1; } if (jm > 12) { jm = 1; jy += 1; }
    const g = toGregorian(jy, jm, 1); state.calMonth = new Date(g.gy, g.gm - 1, g.gd);
  } else {
    state.calMonth = addMonths(state.calMonth, dir);
  }
  render();
}

function exportData() {
  const blob = new Blob([state.store.exportJSON()], { type: 'application/json' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url; a.download = `yadkar-backup-${toISODate(new Date())}.json`; a.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
  toast(L('exportData'));
}

async function importData(file) {
  if (!file) return;
  try { const text = await file.text(); state.store.importJSON(text, { merge: false }); render(); toast(L('importData')); }
  catch (err) { toast(`${err.message}`); }
}

/* ---------- update checker (fixed key: GitHub latest release) ---------- */
async function checkForUpdates(manual = false) {
  try {
    const res = await fetch(UPDATE_CHECK_URL, { headers: { Accept: 'application/vnd.github+json' } });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const remote = versionFromRelease(await res.json());
    if (remote && shouldUpdate(APP_VERSION, remote)) {
      state.updateAvailable = remote;
      render();
      toast(L('updateAvailable') + ' v' + remote, 5000);
      return remote;
    }
    if (manual) { state.updateAvailable = null; render(); toast(L('updateLatest')); }
    return null;
  } catch {
    if (manual) toast(L('updateCheckFailed'));
    return null;
  }
}

/* ---------- init ---------- */
async function init() {
  state.store = await createStore(createWebStorageAdapter('yadkar-state'));
  const s = settings();
  lang = s.lang ?? 'fa';
  theme = s.theme ?? 'auto';
  applyTheme(); applyLang(); render();
  matchMedia('(prefers-color-scheme: dark)').addEventListener?.('change', applyTheme);
  requestNotificationPermission();
  setInterval(checkReminders, 15000);
  checkReminders();
  checkForUpdates();
  setInterval(checkForUpdates, UPDATE_CHECK_INTERVAL_MS);
  if ('serviceWorker' in navigator) {
    navigator.serviceWorker.register('sw.js').catch(() => {});
  }
}

init();
