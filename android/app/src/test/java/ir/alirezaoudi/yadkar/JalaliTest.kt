package ir.alirezaoudi.yadkar

import ir.alirezaoudi.yadkar.data.Jalali
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JalaliTest {
    @Test fun `roundtrip gregorian-jalali`() {
        // 2026-11-27 gregorian = 1405/09/06 jalali (Azar 6, 1405)
        val j = Jalali.toJalali(2026, 11, 27)
        assertEquals(1405, j[0]); assertEquals(9, j[1]); assertEquals(6, j[2])
        val g = Jalali.toGregorian(1405, 9, 6)
        assertEquals(2026, g[0]); assertEquals(11, g[1]); assertEquals(27, g[2])
    }

    @Test fun `known equinox reference`() {
        // Nowruz 1404 = March 21, 2025
        val j = Jalali.toJalali(2025, 3, 21)
        assertEquals(1404, j[0]); assertEquals(1, j[1]); assertEquals(1, j[2])
    }

    @Test fun `leap year esfand 30`() {
        // 1403 is a leap Jalali year -> Esfand has 30 days
        assertEquals(30, Jalali.monthLength(1403, 12))
        assertEquals(29, Jalali.monthLength(1404, 12))
    }

    @Test fun `month lengths`() {
        for (m in 1..6) assertEquals(31, Jalali.monthLength(1404, m))
        for (m in 7..11) assertEquals(30, Jalali.monthLength(1404, m))
    }

    @Test fun `jdn roundtrip across centuries`() {
        for (d in intArrayOf(2451545, 2415021, 2460677)) {
            val j = Jalali.d2j(d)
            val back = Jalali.j2d(j[0], j[1], j[2])
            assertEquals(d, back)
        }
    }
}
