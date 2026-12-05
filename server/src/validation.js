/**
 * Field limits for task payloads.
 *
 * Single-task routes reject the whole request with 400 `invalid_input`; bulk
 * routes (`/v1/tasks/bulk`, `/v1/sync/push`) skip only the offending item and
 * report the reason, so one bad row cannot sink a whole batch.
 */

export const LIMITS = {
  id: 200,
  title: 2000,
  notes: 20000,
  project: 200,
  tag: 100,
  tags: 50,
  batchItems: 1000,
  subtasks: 100,
  subtaskId: 200,
  subtaskTitle: 500,
};

/** Length in characters (unicode code points), not UTF-16 units. */
export function charLen(v) {
  const s = String(v ?? '');
  return [...s].length;
}

/**
 * Returns a list of { field, reason } describing every limit violation.
 * Empty list means the payload is acceptable.
 */
export function taskFieldErrors(t) {
  const out = [];
  const src = t && typeof t === 'object' ? t : {};

  if (src.id !== undefined && src.id !== null) {
    if (charLen(src.id) > LIMITS.id) out.push({ field: 'id', reason: 'too_long', max: LIMITS.id });
  }
  if (charLen(src.title) > LIMITS.title) out.push({ field: 'title', reason: 'too_long', max: LIMITS.title });
  if (charLen(src.notes) > LIMITS.notes) out.push({ field: 'notes', reason: 'too_long', max: LIMITS.notes });
  if (charLen(src.project) > LIMITS.project) out.push({ field: 'project', reason: 'too_long', max: LIMITS.project });

  if (src.tags !== undefined && src.tags !== null && !Array.isArray(src.tags)) {
    out.push({ field: 'tags', reason: 'must_be_array' });
  } else if (Array.isArray(src.tags)) {
    if (src.tags.length > LIMITS.tags) out.push({ field: 'tags', reason: 'too_many', max: LIMITS.tags });
    for (let i = 0; i < src.tags.length; i++) {
      if (charLen(src.tags[i]) > LIMITS.tag) {
        out.push({ field: `tags[${i}]`, reason: 'too_long', max: LIMITS.tag });
        break;
      }
    }
  }

  // Subtasks are optional. Absent/null is fine (it means "none"), an array is
  // checked entry by entry: every entry must be an object, carry a title and
  // stay inside the caps. The whole array is still capped so one task cannot
  // smuggle in an unbounded list.
  if (src.subtasks !== undefined && src.subtasks !== null) {
    if (!Array.isArray(src.subtasks)) {
      out.push({ field: 'subtasks', reason: 'must_be_array' });
    } else {
      if (src.subtasks.length > LIMITS.subtasks) {
        out.push({ field: 'subtasks', reason: 'too_many', max: LIMITS.subtasks });
      }
      const seen = new Set();
      for (let i = 0; i < Math.min(src.subtasks.length, LIMITS.subtasks); i++) {
        const s = src.subtasks[i];
        if (!s || typeof s !== 'object' || Array.isArray(s)) {
          out.push({ field: `subtasks[${i}]`, reason: 'must_be_object' });
          continue;
        }
        const title = typeof s.title === 'string' ? s.title : '';
        if (!title.trim()) out.push({ field: `subtasks[${i}].title`, reason: 'required' });
        else if (charLen(title) > LIMITS.subtaskTitle) {
          out.push({ field: `subtasks[${i}].title`, reason: 'too_long', max: LIMITS.subtaskTitle });
        }
        if (s.id !== undefined && s.id !== null && charLen(s.id) > LIMITS.subtaskId) {
          out.push({ field: `subtasks[${i}].id`, reason: 'too_long', max: LIMITS.subtaskId });
        }
        // A duplicate id inside one task would make "which row is this?" ambiguous.
        if (s.id !== undefined && s.id !== null) {
          const key = String(s.id);
          if (seen.has(key)) out.push({ field: `subtasks[${i}].id`, reason: 'duplicate' });
          seen.add(key);
        }
      }
    }
  }
  return out;
}

/**
 * Batch container size guard (sync/push tasks array, bulk operations array).
 */
export function batchTooLarge(list) {
  return Array.isArray(list) && list.length > LIMITS.batchItems;
}

/**
 * A title is the one thing a task cannot do without: the list, the reminder and the
 * notification all show it, so a blank one is a card with nothing on it.
 *
 * Checked against the raw payload rather than the merged row, so a task that was
 * already blank (written before this rule) can still be edited field by field
 * instead of being locked out.
 *
 * `mode` is 'create' when there is no stored row to fall back on (so the title must
 * be present) and 'update' when an absent title simply means "leave it alone".
 */
export function titleError(raw, mode = 'update') {
  const src = raw && typeof raw === 'object' ? raw : {};
  const present = src.title !== undefined && src.title !== null;
  if (!present) {
    return mode === 'create' ? { field: 'title', reason: 'required' } : null;
  }
  return String(src.title).trim() === '' ? { field: 'title', reason: 'required' } : null;
}
