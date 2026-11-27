import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  toJalaali,
  toGregorian,
  isLeapJalaaliYear,
  jalaaliMonthLength,
  isValidJalaaliDate,
  jalaaliWeek,
} from '../src/core/jalali.js';

test('Nowruz anchors: Farvardin 1 maps to Gregorian New Year day', () => {
  assert.deepEqual(toGregorian(1400, 1, 1), { gy: 2021, gm: 3, gd: 21 });
  assert.deepEqual(toGregorian(1401, 1, 1), { gy: 2022, gm: 3, gd: 21 });
  assert.deepEqual(toGregorian(1402, 1, 1), { gy: 2023, gm: 3, gd: 21 });
  assert.deepEqual(toGregorian(1403, 1, 1), { gy: 2024, gm: 3, gd: 20 });
  assert.deepEqual(toGregorian(1404, 1, 1), { gy: 2025, gm: 3, gd: 21 });
});

test('known conversions', () => {
  assert.deepEqual(toJalaali(2016, 4, 11), { jy: 1395, jm: 1, jd: 23 });
  assert.deepEqual(toGregorian(1395, 1, 23), { gy: 2016, gm: 4, gd: 11 });
  assert.deepEqual(toJalaali(2021, 3, 21), { jy: 1400, jm: 1, jd: 1 });
  // 2024-01-01 is 11 Dey 1402
  assert.deepEqual(toJalaali(2024, 1, 1), { jy: 1402, jm: 10, jd: 11 });
});

test('roundtrip is stable for many dates across years', () => {
  for (let gy = 1990; gy <= 2035; gy++) {
    for (let gm = 1; gm <= 12; gm += 3) {
      for (const gd of [1, 15, 28]) {
        const j = toJalaali(gy, gm, gd);
        const g = toGregorian(j.jy, j.jm, j.jd);
        assert.deepEqual(g, { gy, gm, gd }, `roundtrip failed for ${gy}-${gm}-${gd}`);
      }
    }
  }
});

test('leap years in Jalali', () => {
  assert.equal(isLeapJalaaliYear(1395), true); // 1395 is leap
  assert.equal(isLeapJalaaliYear(1394), false);
  assert.equal(isLeapJalaaliYear(1399), true);
  assert.equal(isLeapJalaaliYear(1403), true);
});

test('month lengths', () => {
  assert.equal(jalaaliMonthLength(1403, 1), 31); // Farvardin
  assert.equal(jalaaliMonthLength(1403, 6), 31); // Shahrivar
  assert.equal(jalaaliMonthLength(1403, 7), 30); // Mehr
  assert.equal(jalaaliMonthLength(1403, 11), 30); // Bahman
  assert.equal(jalaaliMonthLength(1403, 12), 30); // Esfand, leap year
  assert.equal(jalaaliMonthLength(1402, 12), 29); // Esfand, common year
});

test('isValidJalaaliDate', () => {
  assert.equal(isValidJalaaliDate(1394, 12, 30), false);
  assert.equal(isValidJalaaliDate(1395, 12, 30), true);
  assert.equal(isValidJalaaliDate(1403, 7, 31), false); // Mehr has 30 days
  assert.equal(isValidJalaaliDate(1403, 1, 32), false);
  assert.equal(isValidJalaaliDate(1403, 0, 1), false);
});

test('Jalali week starts Saturday', () => {
  // 1400-04-30 was a Friday; containing week spans 1400-04-26 .. 1400-05-01
  const w = jalaaliWeek(1400, 4, 30);
  assert.deepEqual(w.saturday, { jy: 1400, jm: 4, jd: 26 });
  assert.deepEqual(w.friday, { jy: 1400, jm: 5, jd: 1 });
});
