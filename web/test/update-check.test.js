import { test } from 'node:test';
import assert from 'node:assert/strict';
import { compareSemver, versionFromRelease, shouldUpdate } from '../src/core/update-check.js';

test('compareSemver basics', () => {
  assert.equal(compareSemver('0.0.1', '0.0.2'), -1);
  assert.equal(compareSemver('0.0.2', '0.0.2'), 0);
  assert.equal(compareSemver('0.1.0', '0.0.9'), 1);
  assert.equal(compareSemver('1.0.0', '0.9.9'), 1);
  assert.equal(compareSemver('0.0.10', '0.0.9'), 1);
});

test('compareSemver tolerates garbage', () => {
  assert.equal(compareSemver('', '0.0.1'), -1);
  assert.equal(compareSemver('abc', '0.0.1'), -1);
  assert.equal(compareSemver('0.0.1', undefined), 1);
});

test('versionFromRelease parses tags and names', () => {
  assert.equal(versionFromRelease({ tag_name: 'v0.0.4' }), '0.0.4');
  assert.equal(versionFromRelease({ tag_name: 'yadkar-0.1.2' }), '0.1.2');
  assert.equal(versionFromRelease({ name: 'یادکار Yadkar v1.2.3' }), '1.2.3');
  assert.equal(versionFromRelease(null), null);
  assert.equal(versionFromRelease({ tag_name: 'nope' }), null);
});

test('shouldUpdate only when remote is strictly newer', () => {
  assert.equal(shouldUpdate('0.0.4', '0.0.5'), true);
  assert.equal(shouldUpdate('0.0.4', '0.0.4'), false);
  assert.equal(shouldUpdate('0.0.4', '0.0.3'), false);
  assert.equal(shouldUpdate('0.0.4', null), false);
});
