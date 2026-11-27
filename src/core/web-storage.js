/**
 * localStorage adapter (browser). Falls back to memory if unavailable.
 */
import { createMemoryAdapter } from './store.js';

export function createWebStorageAdapter(storageKey = 'yadkar-state') {
  let storage;
  try {
    storage = globalThis.localStorage;
    const probe = `${storageKey}__probe`;
    storage.setItem(probe, '1'); storage.removeItem(probe);
  } catch {
    return createMemoryAdapter(); // private mode / unsupported
  }
  return {
    async load() {
      try { const raw = storage.getItem(storageKey); return raw ? JSON.parse(raw) : null; }
      catch { return null; }
    },
    async save(state) {
      try { storage.setItem(storageKey, JSON.stringify(state)); } catch { /* quota */ }
    },
  };
}
