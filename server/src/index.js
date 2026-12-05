import Fastify from 'fastify';
import cors from '@fastify/cors';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { openDb } from './db.js';
import { authPreHandler, requireScope, createApiKey } from './auth.js';
import { applyTaskPush, pullTasks, nextCursor, rowToTask, normalizeId } from './sync.js';
import { createRateLimiter, ensureIdempotencyTable, getIdempotent, storeIdempotent } from './middleware.js';
import { taskFieldErrors, batchTooLarge, LIMITS, titleError } from './validation.js';
import {
  listTagColors, tagColorMap, tagColorSyncRows,
  applyTagColorsPush, parseTagColorEntries,
} from './tagcolors.js';

const PORT = Number(process.env.PORT || 8787);
const HOST = process.env.HOST || '127.0.0.1';
const DB_PATH = process.env.YADKAR_DB || './data/yadkar.db';
const __dirname = path.dirname(fileURLToPath(import.meta.url));

function parseIntQ(v, def, min = 0, max = Number.MAX_SAFE_INTEGER) {
  const n = Number(v);
  if (!Number.isFinite(n)) return def;
  return Math.max(min, Math.min(max, Math.floor(n)));
}

function paged(items, limit, offset) {
  const total = items.length;
  const slice = items.slice(offset, offset + limit);
  return { items: slice, page: { limit, offset, total, has_more: offset + slice.length < total } };
}

// The server sits behind Caddy on loopback, so without this req.ip is always
// 127.0.0.1 and every per-IP limiter collapses into one global bucket. Trusting
// only loopback means the socket peer must already be the proxy, so a direct
// client cannot spoof X-Forwarded-For.
const TRUST_PROXY = opts_trustProxy();

function opts_trustProxy() {
  const raw = process.env.YADKAR_TRUST_PROXY;
  if (raw === 'false') return false;
  if (raw === 'true') return true;
  return raw || '127.0.0.1';
}

const MAX_UTC_OFFSET_MINUTES = 840;

export function buildServer(opts = {}) {
  const db = opts.db || openDb(opts.dbPath || DB_PATH);
  ensureIdempotencyTable(db);
  const app = Fastify({ logger: opts.logger ?? false, trustProxy: opts.trustProxy ?? TRUST_PROXY });
  app.register(cors, { origin: true });

  const rateLimit = createRateLimiter({
    windowMs: Number(opts.rateWindowMs || process.env.YADKAR_RATE_WINDOW_MS || 60_000),
    max: Number(opts.rateMax || process.env.YADKAR_RATE_MAX || 180),
  });

  // Public registration gets its own stricter per-IP limiter (mass-signup guard).
  // Per-IP only makes sense because trustProxy above resolves the real client.
  const bootstrapRateLimit = createRateLimiter({
    windowMs: Number(opts.bootstrapWindowMs || process.env.YADKAR_BOOTSTRAP_WINDOW_MS || 3_600_000),
    max: Number(opts.bootstrapMax || process.env.YADKAR_BOOTSTRAP_MAX || 10),
  });

  app.get('/healthz', async () => ({ ok: true }));

  app.get('/v1/openapi.json', async (_req, reply) => {
    const p = path.join(__dirname, '..', 'openapi.json');
    const spec = JSON.parse(fs.readFileSync(p, 'utf8'));
    reply.type('application/json').send(spec);
  });

  // Bootstrap: public registration for the publicly distributed app. Anyone
  // can create their own account (user + device + API key); data is isolated
  // per user and every other route requires that user's key. No admin token
  // or password: registration is open by design, guarded only by the per-IP
  // bootstrap rate limit above.
  //
  // Identity is server-generated, always. Accepting a client-supplied user_id
  // meant anyone could mint a full-privilege key for an existing account, so
  // those fields are ignored outright rather than merely validated.
  app.post('/v1/bootstrap', { preHandler: bootstrapRateLimit }, async (req, reply) => {
    const body = req.body || {};
    const userId = crypto.randomUUID();
    const deviceId = crypto.randomUUID();
    const now = Date.now();
    db.prepare('INSERT INTO users (id,email,created_at) VALUES (?,?,?)').run(userId, body.email ?? null, now);
    db.prepare('INSERT INTO devices (id,user_id,name,created_at,last_seen_at) VALUES (?,?,?,?,?)')
      .run(deviceId, userId, body.device_name ?? 'device', now, now);
    const key = createApiKey(db, { userId, deviceId, scopes: 'read,write' });
    return { user_id: userId, device_id: deviceId, api_key: key.raw, api_key_id: key.id, prefix: key.prefix };
  });

  const auth = authPreHandler(db);
  const pre = [auth, rateLimit];

  // idempotency wrapper for mutating endpoints
  async function withIdempotency(req, reply, handler) {
    const key = req.headers['idempotency-key'];
    if (key) {
      const cached = getIdempotent(db, req.auth.userId, key);
      if (cached) {
        reply.code(Number(cached.status_code));
        return JSON.parse(cached.response_body);
      }
    }
    const result = await handler();
    // Only a success is worth replaying. Caching a 4xx pinned that key to the
    // failure: the client's corrected retry — same key, by design a retry — got
    // the old 400 back and the write never happened, so a rejected payload
    // permanently blocked that idempotency key.
    const status = reply.statusCode || 200;
    if (key && status < 400) {
      storeIdempotent(db, req.auth.userId, key, req.method, req.routerPath || req.url, status, result);
    }
    return result;
  }

  app.get('/v1/me', { preHandler: pre }, async (req) => ({ user_id: req.auth.userId, device_id: req.auth.deviceId, scopes: req.auth.scopes }));

  // Task ids are scoped per user now, but an id that already exists in another
  // account must never be silently adopted or overwritten through our own
  // routes: callers get 404, exactly as if it did not exist.
  function taskExistsForOtherUser(id, userId) {
    return !!db.prepare('SELECT 1 AS x FROM tasks WHERE id=? AND user_id<>? LIMIT 1').get(id, userId);
  }

  function listTasks(req, { since = 0, includeDeleted = false, overdue = false, from = null, to = null, done = null } = {}) {
    let rows = pullTasks(db, req.auth.userId, since, 5000);
    if (!includeDeleted) rows = rows.filter(t => !t.deletedAt);
    if (done === true) rows = rows.filter(t => t.done);
    if (done === false) rows = rows.filter(t => !t.done);
    const now = Date.now();
    if (overdue) rows = rows.filter(t => !t.done && !t.deletedAt && t.dueMillis && t.dueMillis < now);
    if (from !== null) rows = rows.filter(t => t.dueMillis !== null && t.dueMillis >= from);
    if (to !== null) rows = rows.filter(t => t.dueMillis !== null && t.dueMillis < to);
    return rows;
  }

  app.get('/v1/tasks', { preHandler: pre }, async (req, reply) => {
    if (!requireScope(req, reply, 'read')) return;
    const limit = parseIntQ(req.query.limit, 100, 1, 500);
    const offset = parseIntQ(req.query.offset, 0, 0, 1_000_000);
    const since = parseIntQ(req.query.since, 0, 0);
    const includeDeleted = req.query.include_deleted === 'true';
    const done = req.query.done === 'true' ? true : req.query.done === 'false' ? false : null;
    const from = req.query.from ? parseIntQ(req.query.from, null, 0) : null;
    const to = req.query.to ? parseIntQ(req.query.to, null, 0) : null;
    const overdue = req.query.overdue === 'true';
    const rows = listTasks(req, { since, includeDeleted, overdue, from, to, done });
    const p = paged(rows, limit, offset);
    return { tasks: p.items, page: p.page, server_time: Date.now() };
  });

  app.get('/v1/tasks/today', { preHandler: pre }, async (req, reply) => {
    if (!requireScope(req, reply, 'read')) return;
    // Day boundaries are the caller's local ones; without an offset we keep the
    // old server-clock (UTC) behaviour.
    const offsetMin = parseIntQ(req.query.utc_offset_minutes, 0, -MAX_UTC_OFFSET_MINUTES, MAX_UTC_OFFSET_MINUTES);
    const offsetMs = offsetMin * 60 * 1000;
    const now = Date.now();
    const start = Math.floor((now + offsetMs) / 86400000) * 86400000 - offsetMs;
    const end = start + 24 * 3600 * 1000;
    const limit = parseIntQ(req.query.limit, 100, 1, 500);
    const offset = parseIntQ(req.query.offset, 0, 0, 1_000_000);
    const rows = listTasks(req, { from: start, to: end, done: false });
    const p = paged(rows, limit, offset);
    return { tasks: p.items, page: p.page, range: { from: start, to: end, utc_offset_minutes: offsetMin }, server_time: Date.now() };
  });

  app.get('/v1/tasks/overdue', { preHandler: pre }, async (req, reply) => {
    if (!requireScope(req, reply, 'read')) return;
    const limit = parseIntQ(req.query.limit, 100, 1, 500);
    const offset = parseIntQ(req.query.offset, 0, 0, 1_000_000);
    const rows = listTasks(req, { overdue: true });
    const p = paged(rows, limit, offset);
    return { tasks: p.items, page: p.page, server_time: Date.now() };
  });

  // Single-task routes answer 400 with the offending fields; batch routes
  // (below) skip just that item and report the reason.
  function rejectInvalidTask(reply, task, mode = 'update') {
    const errors = taskFieldErrors(task);
    // 'none' means the row is merged (part stored data), so its title is not the caller's
    // input: a task written before this rule existed must stay editable.
    if (mode !== 'none') {
      const t = titleError(task, mode);
      if (t) errors.unshift(t);
    }
    if (!errors.length) return false;
    reply.code(400).send({ error: 'invalid_input', fields: errors });
    return true;
  }

  app.post('/v1/tasks', { preHandler: pre }, async (req, reply) => {
    if (!requireScope(req, reply, 'write')) return;
    return withIdempotency(req, reply, async () => {
      const body = req.body || {};
      if (rejectInvalidTask(reply, body, 'create')) return reply;
      const id = normalizeId(body.id);
      const now = Date.now();
      const task = { ...body, id, createdAt: body.createdAt ?? body.created_at ?? now, updatedAt: body.updatedAt ?? body.updated_at ?? now };
      const r = applyTaskPush(db, req.auth.userId, task);
      const row = db.prepare('SELECT * FROM tasks WHERE id=? AND user_id=?').get(id, req.auth.userId);
      reply.code(201);
      return { ...r, task: row ? rowToTask(row) : null };
    });
  });

  app.get('/v1/tasks/:id', { preHandler: pre }, async (req, reply) => {
    if (!requireScope(req, reply, 'read')) return;
    const row = db.prepare('SELECT * FROM tasks WHERE id=? AND user_id=?').get(String(req.params.id), req.auth.userId);
    if (!row || row.deleted_at) return reply.code(404).send({ error: 'not_found' });
    return { task: rowToTask(row) };
  });

  app.put('/v1/tasks/:id', { preHandler: pre }, async (req, reply) => {
    if (!requireScope(req, reply, 'write')) return;
    return withIdempotency(req, reply, async () => {
      const id = String(req.params.id);
      const body = req.body || {};
      const existing = db.prepare('SELECT * FROM tasks WHERE id=? AND user_id=?').get(id, req.auth.userId);
      // A task id that belongs to somebody else must not be reachable at all:
      // no silent create, no edit of the foreign row.
      if (!existing && taskExistsForOtherUser(id, req.auth.userId)) return reply.code(404).send({ error: 'not_found' });
      const merged = existing ? { ...rowToTask(existing), ...body, id } : { ...body, id };
      // The raw body is what the caller meant: a blank title in it is an error, while an
      // absent title just means "keep the stored one".
      if (rejectInvalidTask(reply, body, existing ? 'update' : 'create')) return reply;
      if (rejectInvalidTask(reply, merged, 'none')) return reply;
      merged.updatedAt = body.updatedAt ?? body.updated_at ?? Date.now();
      const r = applyTaskPush(db, req.auth.userId, merged);
      const row = db.prepare('SELECT * FROM tasks WHERE id=? AND user_id=?').get(id, req.auth.userId);
      return { ...r, task: row ? rowToTask(row) : null };
    });
  });

  app.delete('/v1/tasks/:id', { preHandler: pre }, async (req, reply) => {
    if (!requireScope(req, reply, 'write')) return;
    return withIdempotency(req, reply, async () => {
      const id = String(req.params.id);
      const now = Date.now();
      const existing = db.prepare('SELECT * FROM tasks WHERE id=? AND user_id=?').get(id, req.auth.userId);
      if (!existing) return reply.code(404).send({ error: 'not_found' });
      const r = applyTaskPush(db, req.auth.userId, { ...rowToTask(existing), id, deletedAt: now, updatedAt: now });
      return r;
    });
  });

  app.post('/v1/tasks/bulk', { preHandler: pre }, async (req, reply) => {
    if (!requireScope(req, reply, 'write')) return;
    return withIdempotency(req, reply, async () => {
      const ops = Array.isArray(req.body?.operations) ? req.body.operations : [];
      if (batchTooLarge(ops)) {
        return reply.code(400).send({ error: 'batch_too_large', max: LIMITS.batchItems, count: ops.length });
      }
      const results = [];
      const tx = db.transaction(() => {
        for (const op of ops) {
          const type = String(op?.op || op?.type || '').toLowerCase();
          if (type === 'upsert') {
            const t = op.task || op;
            const errors = taskFieldErrors(t);
            if (errors.length) { results.push({ id: t?.id ?? null, applied: false, reason: 'invalid_input', fields: errors }); continue; }
            const id = normalizeId(t.id);
            // An upsert that omits `subtasks` is an update of the other fields,
            // not "clear the checklist": carry the stored list so a partial
            // edit cannot silently drop it. `subtasks: null` still clears.
            const prev = db.prepare('SELECT subtasks FROM tasks WHERE id=? AND user_id=?').get(id, req.auth.userId);
            const carried = t.subtasks === undefined && prev ? { subtasks: rowToTask(prev).subtasks } : {};
            results.push(applyTaskPush(db, req.auth.userId, { ...t, ...carried, id, updatedAt: t.updatedAt ?? t.updated_at ?? Date.now() }));
          } else if (type === 'delete') {
            const id = String(op.id || op.task?.id || '');
            const existing = db.prepare('SELECT * FROM tasks WHERE id=? AND user_id=?').get(id, req.auth.userId);
            if (!existing) { results.push({ id, applied: false, reason: 'not_found' }); continue; }
            const now = Date.now();
            results.push(applyTaskPush(db, req.auth.userId, { ...rowToTask(existing), id, deletedAt: now, updatedAt: now }));
          } else if (type === 'complete') {
            const id = String(op.id || '');
            const existing = db.prepare('SELECT * FROM tasks WHERE id=? AND user_id=?').get(id, req.auth.userId);
            if (!existing) { results.push({ id, applied: false, reason: 'not_found' }); continue; }
            const now = Date.now();
            results.push(applyTaskPush(db, req.auth.userId, { ...rowToTask(existing), id, done: true, doneAt: now, updatedAt: now }));
          } else {
            results.push({ applied: false, reason: 'unknown_op' });
          }
        }
      });
      tx();
      return { results, server_time: Date.now() };
    });
  });

  app.post('/v1/reminders', { preHandler: pre }, async (req, reply) => {
    if (!requireScope(req, reply, 'write')) return;
    return withIdempotency(req, reply, async () => {
      const body = req.body || {};
      const now = Date.now();
      const id = String(body.id || crypto.randomUUID());
      const remindAt = Number(body.remind_at ?? body.remindAt ?? body.remind_millis ?? body.remindMillis);
      if (!Number.isFinite(remindAt)) return reply.code(400).send({ error: 'invalid_remind_at' });
      const task = {
        id,
        title: String(body.title || 'یادآوری'),
        notes: String(body.notes || ''),
        dueMillis: body.due_millis ?? body.dueMillis ?? remindAt,
        hasTime: body.has_time ?? body.hasTime ?? true,
        remindMillis: remindAt,
        priority: body.priority || 'MEDIUM',
        project: body.project || 'Inbox',
        tags: Array.isArray(body.tags) ? body.tags : [],
        createdAt: now,
        updatedAt: now,
      };
      const r = applyTaskPush(db, req.auth.userId, task);
      const row = db.prepare('SELECT * FROM tasks WHERE id=? AND user_id=?').get(id, req.auth.userId);
      reply.code(201);
      return { ...r, task: row ? rowToTask(row) : null };
    });
  });

  app.post('/v1/sync/push', { preHandler: pre }, async (req, reply) => {
    if (!requireScope(req, reply, 'write')) return;
    return withIdempotency(req, reply, async () => {
      const tasks = Array.isArray(req.body?.tasks) ? req.body.tasks : [];
      const tagColors = req.body?.tag_colors ?? req.body?.tagColors ?? null;
      if (batchTooLarge(tasks)) {
        return reply.code(400).send({ error: 'batch_too_large', max: LIMITS.batchItems, count: tasks.length });
      }
      const results = [];
      let colorResults = [];
      const tx = db.transaction(() => {
        for (const t of tasks) {
          const errors = taskFieldErrors(t);
          if (errors.length) { results.push({ id: t?.id ?? null, applied: false, reason: 'invalid_input', fields: errors }); continue; }
          const id = normalizeId(t?.id);
          // Same rule as the bulk route: a push that omits `subtasks` is an update of the
          // other fields, not "clear the checklist". Without this, any client that predates
          // the field — or an agent that PUTs a task without it — silently wiped checklists
          // that were already stored. `subtasks: null` still means "no checklist".
          const prev = db.prepare('SELECT subtasks FROM tasks WHERE id=? AND user_id=?').get(id, req.auth.userId);
          const carried = t.subtasks === undefined && prev ? { subtasks: rowToTask(prev).subtasks } : {};
          results.push(applyTaskPush(db, req.auth.userId, { ...t, ...carried, id }));
        }
        // Colours ride along with the same payload so a device that made an
        // offline colour change uploads it in the same round-trip as its tasks.
        if (tagColors !== null && tagColors !== undefined) {
          const entries = parseTagColorEntries(tagColors);
          if (batchTooLarge(entries)) {
            colorResults = [{ applied: false, reason: 'batch_too_large', max: LIMITS.batchItems, count: entries.length }];
          } else {
            colorResults = applyTagColorsPush(db, req.auth.userId, entries);
          }
        }
      });
      tx();
      return {
        results,
        ...(colorResults.length ? { tag_color_results: colorResults, tag_color_map: tagColorMap(listTagColors(db, req.auth.userId)) } : {}),
        server_time: Date.now(),
      };
    });
  });

  app.post('/v1/sync/pull', { preHandler: pre }, async (req, reply) => {
    if (!requireScope(req, reply, 'read')) return;
    const since = parseIntQ(req.body?.since, 0, 0);
    const sinceId = typeof req.body?.since_id === 'string' && req.body.since_id ? req.body.since_id : null;
    const limit = parseIntQ(req.body?.limit, 500, 1, 1000);
    // Tag colours travel with the same call: they are small, and a second
    // round-trip just to learn them would make an offline-first client show
    // colourless chips until the next sync.
    const colors = tagColorSyncRows(db, req.auth.userId);
    const tasks = pullTasks(db, req.auth.userId, since, limit, sinceId);
    return {
      tasks,
      // Echoed so a client knows exactly where this page ended. `since_id` is
      // what makes the next pull resume inside a group of equal timestamps.
      next: nextCursor(tasks),
      tag_colors: colors,
      tag_color_map: tagColorMap(colors),
      server_time: Date.now(),
    };
  });

  // ---- tag colours -------------------------------------------------------
  // Tasks keep plain string tags; the colour lives here, one row per
  // (user, tag). Both the app and an agent write through these routes, so the
  // server stays the single source of truth and the app pulls it back.
  app.get('/v1/tag-colors', { preHandler: pre }, async (req, reply) => {
    if (!requireScope(req, reply, 'read')) return;
    const rows = listTagColors(db, req.auth.userId);
    return {
      colors: tagColorMap(rows),
      tag_colors: rows.map((r) => ({ tag: r.tag, color: r.color ?? null, updatedAt: Number(r.updated_at) })),
      server_time: Date.now(),
    };
  });

  app.put('/v1/tag-colors', { preHandler: pre }, async (req, reply) => {
    if (!requireScope(req, reply, 'write')) return;
    return withIdempotency(req, reply, async () => {
      // A single {tag, color} object, or a batch {"colors": [...]} /
      // {"colors": {tag: color}} for an agent styling several tags at once.
      const body = req.body || {};
      const batch = body.colors ?? body.tag_colors ?? null;
      const entries = batch === null
        ? [{ tag: body.tag ?? body.name, color: body.color ?? null, updatedAt: body.updatedAt ?? body.updated_at }]
        : parseTagColorEntries(batch);
      if (batchTooLarge(entries)) {
        return reply.code(400).send({ error: 'batch_too_large', max: LIMITS.batchItems, count: entries.length });
      }
      if (!entries.length) return reply.code(400).send({ error: 'invalid_input', fields: [{ field: 'tag', reason: 'required' }] });

      const results = [];
      const tx = db.transaction(() => { results.push(...applyTagColorsPush(db, req.auth.userId, entries)); });
      tx();

      const single = batch === null;
      if (single && results[0] && !results[0].applied && results[0].reason === 'invalid_input') {
        return reply.code(400).send({ error: 'invalid_input', fields: results[0].fields });
      }
      if (single) return { ...results[0] };
      return { results, colors: tagColorMap(listTagColors(db, req.auth.userId)), server_time: Date.now() };
    });
  });

  app.post('/v1/api-keys', { preHandler: pre }, async (req, reply) => {
    if (!requireScope(req, reply, 'write')) return;
    return withIdempotency(req, reply, async () => {
      const scopes = String(req.body?.scopes || 'read,write');
      const key = createApiKey(db, { userId: req.auth.userId, deviceId: req.auth.deviceId, scopes });
      reply.code(201);
      return { id: key.id, api_key: key.raw, prefix: key.prefix, scopes: key.scopes };
    });
  });

  app.get('/v1/api-keys', { preHandler: pre }, async (req, reply) => {
    if (!requireScope(req, reply, 'read')) return;
    const rows = db.prepare('SELECT id,key_prefix,scopes,created_at,last_used_at,revoked_at FROM api_keys WHERE user_id=? ORDER BY created_at DESC').all(req.auth.userId);
    return { keys: rows };
  });

  app.delete('/v1/api-keys/:id', { preHandler: pre }, async (req, reply) => {
    if (!requireScope(req, reply, 'write')) return;
    return withIdempotency(req, reply, async () => {
      const info = db.prepare('UPDATE api_keys SET revoked_at=? WHERE id=? AND user_id=? AND revoked_at IS NULL').run(Date.now(), String(req.params.id), req.auth.userId);
      return { revoked: info.changes > 0 };
    });
  });

  app.get('/v1/sync/status', { preHandler: pre }, async (req) => {
    const count = db.prepare('SELECT COUNT(*) c FROM tasks WHERE user_id=? AND deleted_at IS NULL').get(req.auth.userId).c;
    const last = db.prepare('SELECT MAX(updated_at) m FROM tasks WHERE user_id=?').get(req.auth.userId).m || 0;
    return { tasks: count, last_updated_at: last, server_time: Date.now() };
  });

  return { app, db };
}

if (import.meta.url === `file://${process.argv[1]}`) {
  const { app } = buildServer();
  app.listen({ port: PORT, host: HOST }).then(() => {
    console.log(`yadkar-server listening on http://${HOST}:${PORT}`);
  }).catch((e) => { console.error(e); process.exit(1); });
}
