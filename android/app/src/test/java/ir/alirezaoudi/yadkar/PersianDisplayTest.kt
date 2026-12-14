package ir.alirezaoudi.yadkar

import ir.alirezaoudi.yadkar.data.*
import org.junit.Assert.*
import org.junit.Test

class PersianDisplayTest {
    @Test fun defaultsAndInvalidKeys() {
        assertEquals(PersianDisplay(Digits.PERSIAN, WeekStart.SATURDAY), PersianDisplay.decode(null, null))
        assertEquals(PersianDisplay(), PersianDisplay.decode("bad", "bad"))
        assertEquals(PersianDisplay(Digits.LATIN, WeekStart.MONDAY), PersianDisplay.decode("latin", "monday"))
    }
    @Test fun mixedGeneratedLabelsPreserveOtherCharacters() {
        val value = "صبح ۱۲:3٤ · ۰1٫۵٪ A-۹"
        assertEquals("صبح 12:34 · 01٫5٪ A-9", Digits.LATIN.format(value))
        assertEquals("صبح ۱۲:۳۴ · ۰۱٫۵٪ A-۹", Digits.PERSIAN.format(value))
        assertEquals("", Digits.LATIN.format(""))
    }
    @Test fun headersAndFirstDayUseTheSameRotation() {
        for ((start, first) in listOf(WeekStart.SATURDAY to 0, WeekStart.SUNDAY to 1, WeekStart.MONDAY to 2)) {
            val names = start.order(Jalali.WEEKDAYS_FA.toList())
            assertEquals(Jalali.WEEKDAYS_FA[first], names.first())
            for (day in 0..6) {
                assertEquals((day - first + 7) % 7, start.leading(day))
                assertEquals(Jalali.WEEKDAYS_FA[day], names[start.leading(day)])
            }
        }
    }
}
