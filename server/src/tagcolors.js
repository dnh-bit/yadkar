/**
 * Per-user tag colours.
 *
 * Tasks keep `tags` as plain strings; the colour of a tag lives in its own
 * table keyed by (user_id, tag), so the app's task payloads stay untouched and
 * an existing backup or an older client keeps working.
 *
 * Conflict rule is last-write-wins per tag (not per whole map, and not per
 * task), because two devices editing two different tags must not clobber each
 * other. `color = NULL` is a tombstone: it means "this tag has no colour" and
 * it still carries an updated_at so an older client cannot resurrect a colour
 * the user removed.
 */

export const COLOR_RE = /^#[0-9a-fA-F]{6}$/;
export const MAX_TAG = 100;
export const MAX_ENTRIES = 1000;

/** "#aabbcc" -> "#AABBCC"; anything malformed -> null. */
export function normalizeColor(raw) {
  if (raw === null || raw === undefined) return null;
  const s = String(raw).trim();
  if (!COLOR_RE.test(s)) return null;
  return '#' + s.slice(1).toUpperCase();
}

export function normalizeTag(raw) {
  if (raw === null || raw === undefined) return '';
  return String(raw).trim();
}

/**
 * Field errors for a single {tag, color} entry. `color === null` is a valid
 * "clear this tag's colour" request, so only a non-null colour is checked.
 */
export function tagColorFieldErrors(entry) {
  const out = [];
  const tag = normalizeTag(entry?.tag);
  if (!tag) out.push({ field: 'tag', reason: 'required' });
  else if ([...tag].length > MAX_TAG) out.push({ field: 'tag', reason: 'too_long', max: MAX_TAG });

  const color = entry?.color;
  if (color !== null && color !== undefined && normalizeColor(color) === null) {
    out.push({ field: 'color', reason: 'invalid_hex', expected: '#RRGGBB' });
  }
  return out;
}

/**
 * Accepts either a map {"درس": "#2563EB"} or a list
 * [{"tag":"درس","color":"#2563EB","updatedAt":123}]. The list form is what the
 * app pushes; the map form keeps simple agent payloads short.
 */
export function parseTagColorEntries(raw) {
  if (Array.isArray(raw)) {
    return raw.map((e) => ({
      tag: normalizeTag(e?.tag ?? e?.name),
      color: e?.color === undefined ? null : e.color,
      updatedAt: e?.updatedAt ?? e?.updated_at ?? null,
    }));
  }
  if (raw && typeof raw === 'object') {
    return Object.entries(raw).map(([tag, color]) => ({ tag: normalizeTag(tag), color, updatedAt: null }));
  }
  return [];
}

function stamp(value) {
  if (value === null || value === undefined || value === '') return null;
  const n = Number(value);
  return Number.isFinite(n) ? Math.floor(n) : null;
}

/**
 * Store one colour with per-tag LWW. Returns the effective state so a client
 * that lost the race can correct itself immediately instead of waiting for the
 * next pull.
 */
export function setTagColor(db, userId, { tag, color, updatedAt }) {
  const name = normalizeTag(tag);
  const next = color === null || color === undefined ? null : normalizeColor(color);
  const existing = db.prepare('SELECT tag,color,updated_at FROM tag_colors WHERE user_id=? AND tag=?').get(userId, name);
  const now = stamp(updatedAt) ?? Date.now();

  if (existing && now <= Number(existing.updated_at)) {
    return {
      tag: name,
      color: existing.color ?? null,
      updatedAt: Number(existing.updated_at),
      applied: false,
      reason: 'stale',
    };
  }

  db.prepare(`
    INSERT INTO tag_colors (user_id,tag,color,updated_at) VALUES (?,?,?,?)
    ON CONFLICT(user_id,tag) DO UPDATE SET color=excluded.color, updated_at=excluded.updated_at
  `).run(userId, name, next, now);

  return { tag: name, color: next, updatedAt: now, applied: true };
}

export function listTagColors(db, userId) {
  return db.prepare('SELECT tag,color,updated_at FROM tag_colors WHERE user_id=? ORDER BY tag ASC').all(userId);
}

/** {tag: "#RRGGBB"} — tombstones are omitted, which is what a UI wants. */
export function tagColorMap(rows) {
  const out = {};
  for (const r of rows) if (r.color) out[r.tag] = r.color;
  return out;
}

/** {tag: updatedAt} so a client can run its own LWW for the map view. */
export function tagColorVersions(rows) {
  const out = {};
  for (const r of rows) out[r.tag] = Number(r.updated_at);
  return out;
}

/** Full sync view, tombstones included. */
export function tagColorSyncRows(db, userId) {
  return listTagColors(db, userId).map((r) => ({
    tag: r.tag,
    color: r.color ?? null,
    updatedAt: Number(r.updated_at),
  }));
}

/**
 * Batch apply for /v1/sync/push: one bad entry is skipped with a reason, the
 * rest still land (same contract as task rows).
 */
export function applyTagColorsPush(db, userId, entries) {
  const results = [];
  for (const entry of entries) {
    const errors = tagColorFieldErrors(entry);
    if (errors.length) {
      results.push({ tag: entry?.tag ?? null, applied: false, reason: 'invalid_input', fields: errors });
      continue;
    }
    results.push(setTagColor(db, userId, entry));
  }
  return results;
}
