/**
 * Update checker — pure logic + fetch wiring kept separate for tests.
 * compareSemver(a, b): -1 if a<b, 0 equal, 1 if a>b.
 */
export function compareSemver(a, b) {
  const pa = String(a ?? '').split('.').map((n) => parseInt(n, 10) || 0);
  const pb = String(b ?? '').split('.').map((n) => parseInt(n, 10) || 0);
  const len = Math.max(pa.length, pb.length);
  for (let i = 0; i < len; i++) {
    const x = pa[i] ?? 0; const y = pb[i] ?? 0;
    if (x < y) return -1;
    if (x > y) return 1;
  }
  return 0;
}

/** Extract version from a GitHub latest-release API payload. */
export function versionFromRelease(payload) {
  if (!payload || typeof payload !== 'object') return null;
  const tag = payload.tag_name ?? payload.name;
  if (typeof tag !== 'string') return null;
  const m = /(\d+\.\d+\.\d+)/.exec(tag);
  return m ? m[1] : null;
}

/** Should we prompt? true when remote > local. */
export function shouldUpdate(localVersion, remoteVersion) {
  const r = compareSemver(remoteVersion, localVersion);
  return r > 0;
}
