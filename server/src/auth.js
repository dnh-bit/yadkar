import crypto from 'node:crypto';

export function hashKey(raw) {
  return crypto.createHash('sha256').update(String(raw)).digest('hex');
}

export function generateApiKey() {
  const raw = 'yk_' + crypto.randomBytes(32).toString('base64url');
  const prefix = raw.slice(0, 12);
  return { raw, prefix, hash: hashKey(raw) };
}

export function createApiKey(db, { userId, deviceId = null, scopes = 'read,write' }) {
  const { raw, prefix, hash } = generateApiKey();
  const id = crypto.randomUUID();
  const now = Date.now();
  db.prepare('INSERT INTO api_keys (id,user_id,device_id,key_prefix,key_hash,scopes,created_at) VALUES (?,?,?,?,?,?,?)')
    .run(id, userId, deviceId, prefix, hash, scopes, now);
  return { id, raw, prefix, scopes, created_at: now };
}

export function resolveApiKey(db, rawKey) {
  if (!rawKey) return null;
  const hash = hashKey(rawKey);
  const row = db.prepare('SELECT * FROM api_keys WHERE key_hash=? AND revoked_at IS NULL').get(hash);
  if (!row) return null;
  db.prepare('UPDATE api_keys SET last_used_at=? WHERE id=?').run(Date.now(), row.id);
  return row;
}

export function authPreHandler(db) {
  return async (req, reply) => {
    const hdr = req.headers.authorization || '';
    const raw = hdr.startsWith('Bearer ') ? hdr.slice(7).trim() : null;
    const key = resolveApiKey(db, raw);
    if (!key) return reply.code(401).send({ error: 'unauthorized' });
    req.auth = { userId: key.user_id, deviceId: key.device_id, scopes: String(key.scopes || '').split(',').map(s=>s.trim()).filter(Boolean), keyId: key.id };
  };
}

export function requireScope(req, reply, scope) {
  const scopes = req.auth?.scopes || [];
  if (!scopes.includes(scope)) {
    reply.code(403).send({ error: 'forbidden', missing: scope });
    return false;
  }
  return true;
}
