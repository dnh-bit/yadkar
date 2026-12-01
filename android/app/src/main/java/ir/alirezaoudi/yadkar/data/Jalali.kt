package ir.alirezaoudi.yadkar.data

/**
 * Jalali (Persian) calendar — Borkowski algorithm, ported from jalaali-js (MIT).
 * Exact for years -61..3177.
 */
object Jalali {
    private val BREAKS = intArrayOf(
        -61, 9, 38, 199, 426, 686, 756, 818, 1111, 1181,
        1210, 1635, 2060, 2097, 2192, 2262, 2324, 2394, 2456, 3178
    )
    const val MIN_YEAR = -61
    const val MAX_YEAR = 3177

    private fun div(a: Int, b: Int) = a / b
    private fun mod(a: Int, b: Int) = a - a / b * b

    private fun jalCal(jy: Int): IntArray {
        require(jy in MIN_YEAR..MAX_YEAR) { "Invalid Jalaali year $jy" }
        val gy = jy + 621
        var leapJ = -14
        var jp = BREAKS[0]
        var jump = 0
        for (i in 1 until BREAKS.size) {
            val jm = BREAKS[i]
            jump = jm - jp
            if (jy < jm) break
            leapJ += div(jump, 33) * 8 + div(mod(jump, 33), 4)
            jp = jm
        }
        val n = jy - jp
        leapJ += div(n, 33) * 8 + div(mod(n, 33) + 3, 4)
        if (mod(jump, 33) == 4 && jump - n == 4) leapJ += 1
        val leapG = div(gy, 4) - div((div(gy, 100) + 1) * 3, 4) - 150
        val march = 20 + leapJ - leapG
        return intArrayOf(gy, march, jump, n)
    }

    private fun leapFromCycle(jump: Int, n: Int): Int {
        var adjusted = n
        if (jump - n < 6) adjusted = n - jump + div(jump + 4, 33) * 33
        var leap = mod(mod(adjusted + 1, 33) - 1, 4)
        if (leap == -1) leap = 4
        return leap
    }

    private fun isLeap(jy: Int): Boolean = run {
        var jp = BREAKS[0]; var jump = 0
        for (i in 1 until BREAKS.size) {
            val jm = BREAKS[i]; jump = jm - jp
            if (jy < jm) break
            jp = jm
        }
        leapFromCycle(jump, jy - jp) == 0
    }

    fun g2d(gy: Int, gm: Int, gd: Int): Int {
        var d = div((gy + div(gm - 8, 6) + 100100) * 1461, 4) +
                div(153 * mod(gm + 9, 12) + 2, 5) + gd - 34840408
        d -= div(div(gy + 100100 + div(gm - 8, 6), 100) * 3, 4) - 752
        return d
    }

    fun d2g(jdn: Int): IntArray {
        var j = 4 * jdn + 139361631
        j += div(div(4 * jdn + 183187720, 146097) * 3, 4) * 4 - 3908
        val i = div(mod(j, 1461), 4) * 5 + 308
        val gd = div(mod(i, 153), 5) + 1
        val gm = mod(div(i, 153), 12) + 1
        val gy = div(j, 1461) - 100100 + div(8 - gm, 6)
        return intArrayOf(gy, gm, gd)
    }

    fun j2d(jy: Int, jm: Int, jd: Int): Int {
        val r = jalCal(jy)
        return g2d(r[0], 3, r[1]) + (jm - 1) * 31 - div(jm, 7) * (jm - 7) + jd - 1
    }

    fun d2j(jdn: Int): IntArray {
        val gy = d2g(jdn)[0]
        var jy = minOf(gy - 621, MAX_YEAR)
        val r = jalCal(jy)
        val leap = leapFromCycle(r[2], r[3])
        val jdn1f = g2d(r[0], 3, r[1])
        var k = jdn - jdn1f
        if (k >= 0) {
            if (k <= 185) return intArrayOf(jy, 1 + div(k, 31), mod(k, 31) + 1)
            k -= 186
        } else {
            jy -= 1
            k += 179
            if (leap == 1) k += 1
        }
        return intArrayOf(jy, 7 + div(k, 30), mod(k, 30) + 1)
    }

    fun toJalali(gy: Int, gm: Int, gd: Int): IntArray = d2j(g2d(gy, gm, gd))
    fun toGregorian(jy: Int, jm: Int, jd: Int): IntArray = d2g(j2d(jy, jm, jd))
    fun isLeapYear(jy: Int): Boolean = isLeap(jy)
    fun monthLength(jy: Int, jm: Int): Int =
        if (jm <= 6) 31 else if (jm <= 11) 30 else if (isLeap(jy)) 30 else 29

    val MONTHS_FA = listOf(
        "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
        "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"
    )
    val WEEKDAYS_FA = listOf("شنبه", "یکشنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنجشنبه", "جمعه")
}
