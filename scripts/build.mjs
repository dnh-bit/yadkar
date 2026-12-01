#!/usr/bin/env node
/**
 * Build a distributable static web bundle in dist/. Zero dependencies.
 * (Packaging only — nothing is compiled; the app is already plain ES modules.)
 */
import { cp, rm, mkdir, writeFile, readFile } from 'node:fs/promises';
import { execSync } from 'node:child_process';

const ROOT = new URL('..', import.meta.url).pathname;
const DIST = `${ROOT}dist`;

const pkg = JSON.parse(await readFile(`${ROOT}package.json`, 'utf8'));

await rm(DIST, { recursive: true, force: true });
await mkdir(DIST, { recursive: true });

const webEntries = ['index.html', 'css', 'src', 'assets', 'sw.js', 'manifest.webmanifest'];
for (const e of webEntries) {
  await cp(`${ROOT}web/${e}`, `${DIST}/${e}`, { recursive: true });
}
for (const e of ['README.md', 'LICENSE']) {
  await cp(`${ROOT}${e}`, `${DIST}/${e}`);
}

let commit = 'unknown';
try { commit = execSync('git rev-parse HEAD', { cwd: ROOT }).toString().trim(); } catch { /* no git */ }

await writeFile(`${DIST}/build-info.json`, JSON.stringify({
  name: pkg.name,
  version: pkg.version,
  commit,
  builtAt: new Date().toISOString(),
}, null, 2));

console.log(`built ${pkg.name}@${pkg.version} -> dist/ (commit ${commit.slice(0, 8)})`);
