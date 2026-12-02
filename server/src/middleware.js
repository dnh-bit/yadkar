/**
 * Simple in-memory rate limit + idempotency helpers for single-process server.
 */

export function createRateLimiter({ windowMs = 60_000, max = 120 } = {}) {
  const buckets = new Map(); // keyId -> { count, resetAt }
  return async function rateLimit(req, reply) {
    const id = req.auth?.keyId || req.ip || 'anon';
    const now = Date.now();
    let b = buckets.get(id);
    if (!b || now >= b.resetAt) {
      b = { count: 0, resetAt: now + windowMs };
      buckets.set(id, b);
    }
    b.count += 1;
    reply.header('X-RateLimit-Limit', String(max));
    reply.header('X-RateLimit-Remaining', String(Math.max(0, max - b.count)));
    reply.header('X-RateLimit-Reset', String(Math.ceil(b.resetAt / 1000)));
    if (b.count > max) {
      return reply.code(429).send({ error: 'rate_limited', retry_after_ms: b.resetAt - now });
    }
  };
}

export function ensureIdempotencyTable(db) {
  db.exec(`
    CREATE TABLE IF NOT EXISTS idempotency_keys (
      user_id TEXT NOT NULL,
      idem_key TEXT NOT NULL,
      method TEXT NOT NULL,
      path TEXT NOT NULL,
      status_code INTEGER NOT NULL,
      response_body TEXT NOT NULL,
      created_at INTEGER NOT NULL,
      PRIMARY KEY (user_id, idem_key)
    );
    CREATE INDEX IF NOT EXISTS idx_idem_created ON idempotency_keys(created_at);
  `);
}

export function getIdempotent(db, userId, key) {
  if (!key) return null;
  const row = db.prepare('SELECT * FROM idempotency_keys WHERE user_id=? AND idem_key=?').get(userId, String(key));
  if (!row) return null;
  // expire after 24h
  if (Date.now() - Number(row.created_at) > 24 * 3600 * 1000) {
    db.prepare('DELETE FROM idempotency_keys WHERE user_id=? AND idem_key=?').run(userId, String(key));
    return null;
  }
  return row;
}

export function storeIdempotent(db, userId, key, method, path, statusCode, body) {
  if (!key) return;
  db.prepare(`
    INSERT OR REPLACE INTO idempotency_keys (user_id,idem_key,method,path,status_code,response_body,created_at)
    VALUES (?,?,?,?,?,?,?)
  `).run(userId, String(key), method, path, statusCode, JSON.stringify(body ?? null), Date.now());
}
