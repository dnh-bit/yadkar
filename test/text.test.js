import { test } from 'node:test';
import assert from 'node:assert/strict';
import { normalizeFa, normalizeDigits, faDigits, escapeHtml } from '../src/core/text.js';

test('normalizeDigits converts Persian and Arabic-Indic digits', () => {
  assert.equal(normalizeDigits('۱۲۳۴۵۶۷۸۹۰'), '1234567890');
  assert.equal(normalizeDigits('١٢٣٤٥٦٧٨٩٠'), '1234567890');
  assert.equal(normalizeDigits('ساعت ۵:۳۰'), 'ساعت 5:30');
  assert.equal(normalizeDigits('mixed 42'), 'mixed 42');
});

test('faDigits converts latin digits to Persian', () => {
  assert.equal(faDigits('1234'), '۱۲۳۴');
  assert.equal(faDigits('a1b2'), 'a۱b۲');
});

test('normalizeFa unifies Arabic/Persian letter variants', () => {
  assert.equal(normalizeFa('ي'), 'ی'); // Arabic yeh -> Farsi yeh
  assert.equal(normalizeFa('ك'), 'ک'); // Arabic kaf -> Farsi kaf
  assert.equal(normalizeFa('آ'), 'ا');
  assert.equal(normalizeFa('أ'), 'ا');
  assert.equal(normalizeFa('إ'), 'ا');
  assert.equal(normalizeFa('ة'), 'ه');
  assert.equal(normalizeFa('ؤ'), 'و');
  assert.equal(normalizeFa('ئ'), 'ی');
});

test('normalizeFa removes diacritics, kashida, tatweel', () => {
  assert.equal(normalizeFa('مُحَمَّد'), 'محمد');
  assert.equal(normalizeFa('سلام'), 'سلام');
  assert.equal(normalizeFa('سـلـام'), 'سلام');
});

test('normalizeFa treats ZWNJ and half-space like space', () => {
  assert.equal(normalizeFa('می‌رود'), normalizeFa('می رود'));
  assert.equal(normalizeFa('می‌رود'), 'می رود');
});

test('normalizeFa lowercases and trims latin', () => {
  assert.equal(normalizeFa('  Hello WORLD  '), 'hello world');
});

test('search matching works across variants', () => {
  const haystack = normalizeFa('خرید نان تازه');
  assert.ok(haystack.includes(normalizeFa('نان')));
  assert.equal(normalizeFa('كيف'), normalizeFa('کیف'));
});

test('escapeHtml escapes dangerous characters', () => {
  assert.equal(escapeHtml('<img src=x onerror="alert(1)">'), '&lt;img src=x onerror=&quot;alert(1)&quot;&gt;');
  assert.equal(escapeHtml("a & b 'c'"), 'a &amp; b &#39;c&#39;');
});
