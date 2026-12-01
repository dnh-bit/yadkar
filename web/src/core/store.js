/**
 * Task store with pluggable persistence adapter.
 * Adapter interface: { async load(): state|null, async save(state) }
 */
import { createTask, applyTaskPatch, toggleComplete } from './model.js';
import { queryTasks } from './filters.js';
import { newId } from './ids.js';

export const SCHEMA_VERSION = 1;

export const DEFAULT_SETTINGS = {
  lang: 'fa',
  theme: 'auto', // 'light' | 'dark' | 'auto'
  firstDayOfWeek: 6, // Saturday (Persian) ; 1 Monday, 0 Sunday
  calendar: 'jalali', // 'jalali' | 'gregorian'
  startOfDay: '00:00',
  defaultPriority: 'none',
  defaultReminderMinutes: null,
  notificationsEnabled: true,
  soundEnabled: true,
};

function emptyState() {
  return {
    schemaVersion: SCHEMA_VERSION,
    tasks: [],
    projects: [],
    settings: { ...DEFAULT_SETTINGS },
    updatedAt: null,
  };
}

/** Memory adapter for tests. */
export function createMemoryAdapter(initial = null) {
  return {
    saved: initial ?? null,
    async load() { return this.saved ? structuredClone(this.saved) : null; },
    async save(state) { this.saved = structuredClone(state); },
  };
}

function sanitizeImported(rawTasks, now) {
  if (!Array.isArray(rawTasks)) return [];
  const out = [];
  for (const raw of rawTasks) {
    if (!raw || typeof raw !== 'object') continue;
    // ignore prototype-polluting keys
    const { __proto__, constructor, prototype, ...safe } = raw;
    const t = createTask(safe, now);
    if (!t.title) continue; // skip title-less
    out.push(t);
  }
  return out;
}

function migrate(state) {
  // Forward-compatible migrations. schemaVersion 1 is current.
  const base = emptyState();
  const merged = {
    ...base,
    ...state,
    settings: { ...base.settings, ...(state?.settings ?? {}) },
    schemaVersion: SCHEMA_VERSION,
  };
  merged.tasks = sanitizeImported(merged.tasks, new Date());
  merged.projects = Array.isArray(merged.projects) ? merged.projects.filter((p) => typeof p === 'string') : [];
  return merged;
}

export async function createStore(adapter, { now = () => new Date() } = {}) {
  const nowFn = typeof now === 'function' ? now : () => (now instanceof Date ? now : new Date(now));
  const nowIso = () => nowFn().toISOString();
  let state = migrate((await adapter.load()) ?? emptyState());

  const persist = async () => { state.updatedAt = nowIso(); await adapter.save(state); };

  return {
    // ---- tasks ----
    getTasks(opts = {}) {
      const { includeDeleted = false, includeArchived = false, ...criteria } = opts;
      if (Object.keys(criteria).length === 0) {
        return state.tasks.filter((t) => (includeDeleted || !t.deletedAt) && (includeArchived || !t.archivedAt));
      }
      return queryTasks(state.tasks, { includeDeleted, includeArchived, ...criteria }, nowFn());
    },
    getTask(id) { return state.tasks.find((t) => t.id === id) ?? null; },
    addTask(partial) {
      const task = createTask(partial, nowFn());
      state.tasks.push(task);
      persist();
      return task;
    },
    updateTask(id, patch) {
      const idx = state.tasks.findIndex((t) => t.id === id);
      if (idx === -1) return null;
      state.tasks[idx] = applyTaskPatch(state.tasks[idx], patch, nowFn());
      persist();
      return state.tasks[idx];
    },
    /** Mark complete; for recurring tasks insert next occurrence. Returns {task,next}. */
    completeTask(id) {
      const task = this.getTask(id);
      if (!task) return null;
      const result = toggleComplete(task, nowFn());
      const idx = state.tasks.findIndex((t) => t.id === id);
      state.tasks[idx] = result.task;
      if (result.next) state.tasks.push(result.next);
      persist();
      return result;
    },
    /** Soft delete (trash). */
    deleteTask(id) { return this.updateTask(id, { deletedAt: nowIso() }); },
    restoreTask(id) { return this.updateTask(id, { deletedAt: null }); },
    purgeTask(id) { const n = state.tasks.length; state.tasks = state.tasks.filter((t) => t.id !== id); if (state.tasks.length !== n) persist(); },
    emptyTrash() { state.tasks = state.tasks.filter((t) => !t.deletedAt); persist(); },
    archiveTask(id) { return this.updateTask(id, { archivedAt: nowIso() }); },
    unarchiveTask(id) { return this.updateTask(id, { archivedAt: null }); },

    // ---- projects ----
    getProjects() { return [...state.projects]; },
    addProject(name) {
      const n = String(name ?? '').trim();
      if (n && !state.projects.includes(n)) { state.projects.push(n); persist(); }
    },
    removeProject(name) { state.projects = state.projects.filter((p) => p !== name); persist(); },

    // ---- settings ----
    getSettings() { return { ...state.settings }; },
    updateSettings(patch) { state.settings = { ...state.settings, ...patch }; persist(); return this.getSettings(); },

    // ---- persistence ----
    exportJSON() { return JSON.stringify(state, null, 2); },
    importJSON(json, { merge = false } = {}) {
      let incoming;
      try { incoming = typeof json === 'string' ? JSON.parse(json) : json; }
      catch { throw new Error('invalid JSON'); }
      // Accept either our envelope {schemaVersion,tasks,...} or a bare task array.
      const incomingState = Array.isArray(incoming)
        ? migrate({ ...emptyState(), tasks: incoming })
        : migrate(incoming ?? {});
      if (merge) {
        const existingIds = new Set(state.tasks.map((t) => t.id));
        for (const t of incomingState.tasks) {
          if (existingIds.has(t.id)) { t.id = newId(); } // avoid id collision
          state.tasks.push(t);
        }
        for (const p of incomingState.projects) if (!state.projects.includes(p)) state.projects.push(p);
      } else {
        state = incomingState;
      }
      persist();
    },
    replaceState(s) { state = migrate(s); persist(); },
    getState() { return structuredClone(state); },

    async flush() { await persist(); },
  };
}
