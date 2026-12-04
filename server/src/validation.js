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
  return out;
}

/** Batch container size guard (sync/push tasks array, bulk operations array). */
export function batchTooLarge(list) {
  return Array.isArray(list) && list.length > LIMITS.batchItems;
}
