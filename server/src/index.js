import Fastify from 'fastify';
import cors from '@fastify/cors';
import crypto from 'node:crypto';
import { openDb } from './db.js';
import { authPreHandler, requireScope, createApiKey } from './auth.js';
import { applyTaskPush, pullTasks, rowToTask } from './sync.js';

const PORT = Number(process.env.PORT || 8787);
const HOST = process.env.HOST || '127.0.0.1';
const DB_PATH = process.env.YADKAR_DB || './data/yadkar.db';

export function buildServer(opts = {}) {
  const db = opts.db || openDb(opts.dbPath || DB_PATH);
  const app = Fastify({ logger: opts.logger ?? false });
  app.register(cors, { origin: true });

  app.get('/healthz', async () => ({ ok: true }));

  // Bootstrap: create user+device+api key (for first run / self-host). In production put behind admin secret.
  app.post('/v1/bootstrap', async (req, reply) => {
    const admin = process.env.YADKAR_ADMIN_TOKEN;
    if (admin) {
      const got = req.headers['x-admin-token'];
      if (got !== admin) return reply.code(401).send({ error: 'unauthorized' });
    }
    const body = req.body || {};
    const userId = body.user_id || crypto.randomUUID();
    const deviceId = body.device_id || crypto.randomUUID();
    const now = Date.now();
    db.prepare('INSERT OR IGNORE INTO users (id,email,created_at) VALUES (?,?,?)').run(userId, body.email ?? null, now);
    db.prepare('INSERT OR IGNORE INTO devices (id,user_id,name,created_at,last_seen_at) VALUES (?,?,?,?,?)')
      .run(deviceId, userId, body.device_name ?? 'device', now, now);
    const key = createApiKey(db, { userId, deviceId, scopes: 'read,write' });
    return { user_id: userId, device_id: deviceId, api_key: key.raw, api_key_id: key.id, prefix: key.prefix };
  });

  const auth = authPreHandler(db);

  app.get('/v1/me', { preHandler: auth }, async (req) => ({ user_id: req.auth.userId, device_id: req.auth.deviceId, scopes: req.auth.scopes }));

  app.get('/v1/tasks', { preHandler: auth }, async (req, reply) => {
    if (!requireScope(req, reply, 'read')) return;
    const since = Number(req.query.since || 0);
    const includeDeleted = req.query.include_deleted === 'true';
    const rows = pullTasks(db, req.auth.userId, since, Number(req.query.limit || 500));
    return { tasks: includeDeleted ? rows : rows.filter(t => !t.deletedAt), server_time: Date.now() };
  });

  app.post('/v1/sync/push', { preHandler: auth }, async (req, reply) => {
    if (!requireScope(req, reply, 'write')) return;
    const tasks = Array.isArray(req.body?.tasks) ? req.body.tasks : [];
    const results = [];
    const tx = db.transaction(() => {
      for (const t of tasks) results.push(applyTaskPush(db, req.auth.userId, t));
    });
    tx();
    return { results, server_time: Date.now() };
  });

  app.post('/v1/sync/pull', { preHandler: auth }, async (req, reply) => {
    if (!requireScope(req, reply, 'read')) return;
    const since = Number(req.body?.since || 0);
    const limit = Number(req.body?.limit || 500);
    return { tasks: pullTasks(db, req.auth.userId, since, limit), server_time: Date.now() };
  });

  app.put('/v1/tasks/:id', { preHandler: auth }, async (req, reply) => {
    if (!requireScope(req, reply, 'write')) return;
    const id = String(req.params.id);
    const body = req.body || {};
    const task = { ...body, id, updated_at: body.updated_at ?? body.updatedAt ?? Date.now() };
    const r = applyTaskPush(db, req.auth.userId, task);
    return r;
  });

  app.delete('/v1/tasks/:id', { preHandler: auth }, async (req, reply) => {
    if (!requireScope(req, reply, 'write')) return;
    const id = String(req.params.id);
    const now = Date.now();
    const existing = db.prepare('SELECT * FROM tasks WHERE id=? AND user_id=?').get(id, req.auth.userId);
    if (!existing) return reply.code(404).send({ error: 'not_found' });
    const r = applyTaskPush(db, req.auth.userId, { ...rowToTask(existing), id, deletedAt: now, updatedAt: now });
    return r;
  });

  app.post('/v1/api-keys', { preHandler: auth }, async (req, reply) => {
    if (!requireScope(req, reply, 'write')) return;
    const scopes = String(req.body?.scopes || 'read,write');
    const key = createApiKey(db, { userId: req.auth.userId, deviceId: req.auth.deviceId, scopes });
    return { id: key.id, api_key: key.raw, prefix: key.prefix, scopes: key.scopes };
  });

  app.get('/v1/api-keys', { preHandler: auth }, async (req, reply) => {
    if (!requireScope(req, reply, 'read')) return;
    const rows = db.prepare('SELECT id,key_prefix,scopes,created_at,last_used_at,revoked_at FROM api_keys WHERE user_id=? ORDER BY created_at DESC').all(req.auth.userId);
    return { keys: rows };
  });

  app.delete('/v1/api-keys/:id', { preHandler: auth }, async (req, reply) => {
    if (!requireScope(req, reply, 'write')) return;
    const info = db.prepare('UPDATE api_keys SET revoked_at=? WHERE id=? AND user_id=? AND revoked_at IS NULL').run(Date.now(), String(req.params.id), req.auth.userId);
    return { revoked: info.changes > 0 };
  });

  app.get('/v1/sync/status', { preHandler: auth }, async (req) => {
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
