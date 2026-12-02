package ir.alirezaoudi.yadkar

import ir.alirezaoudi.yadkar.data.*
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class RecurrenceTest {
    private fun cal(y:Int,m:Int,d:Int,hh:Int=9,mm:Int=30): Long = Calendar.getInstance().apply {
        set(y,m-1,d,hh,mm,0); set(Calendar.MILLISECOND,0)
    }.timeInMillis

    private fun j(ms: Long): IntArray = calMs(ms).let { Jalali.toJalali(it.get(Calendar.YEAR), it.get(Calendar.MONTH)+1, it.get(Calendar.DAY_OF_MONTH)) }
    private fun calMs(ms:Long)=Calendar.getInstance().apply{timeInMillis=ms}
    private fun hm(ms:Long)=calMs(ms).let{it.get(Calendar.HOUR_OF_DAY) to it.get(Calendar.MINUTE)}

    @Test fun daily_due_mode() {
        val base = cal(2026,3,20,9,0) // 1405/01/01
        val r = RecurrenceRule(RepeatFreq.DAILY,1, mode=RepeatMode.DUE)
        val n = Recurrence.nextDue(base,r, base + 5*3600_000L)!!
        assertEquals(base + 24*3600_000L, n)
    }

    @Test fun daily_completed_mode_preserves_time() {
        val due = cal(2026,3,20,9,30)
        val completed = cal(2026,3,21,18,45)
        val r = RecurrenceRule(RepeatFreq.DAILY,1, mode=RepeatMode.COMPLETED)
        val n = Recurrence.nextDue(due,r, completed)!!
        val jn = j(n); val hmn = hm(n)
        assertArrayEquals(intArrayOf(1405,1,2), jn) // next day from completion
        assertEquals(9 to 30, hmn) // time preserved from original due
    }

    @Test fun weekly_selected_days() {
        // 2026-03-21 is Sat
        val base = cal(2026,3,21,8,0)
        val r = RecurrenceRule(RepeatFreq.WEEKLY,1, daysOfWeek=setOf(Calendar.MONDAY, Calendar.WEDNESDAY))
        val n = Recurrence.nextDue(base,r)!!
        assertEquals(Calendar.MONDAY, calMs(n).get(Calendar.DAY_OF_WEEK))
    }

    @Test fun monthly_dom_clamps_esfand_29() {
        // 1404 is not leap? 1404 Esfand 29 days? 1403 leap had 30. 1404 -> 29.
        val due = cal(2026,1,31,10,0) // 1404/11/11
        val jDue = j(due)
        val r = RecurrenceRule(RepeatFreq.MONTHLY_DOM,1, dayOfMonth=30, mode=RepeatMode.DUE)
        // move to month before Esfand: set base to 1404/11/30
        val baseG = Jalali.toGregorian(1404,11,30)
        val base = cal(baseG[0],baseG[1],baseG[2],10,0)
        val n = Recurrence.nextDue(base,r)!!
        val jn = j(n)
        assertEquals(1404, jn[0]); assertEquals(12, jn[1])
        assertEquals(29, jn[2]) // Esfand 1404 has 29
    }

    @Test fun monthly_dom_leap_esfand_30() {
        val baseG = Jalali.toGregorian(1402,12,30) // 1402 leap? check
        // find a leap year: 1403 is leap
        assertTrue(Jalali.isLeapYear(1403))
        val base2 = run { val g=Jalali.toGregorian(1403,11,30); cal(g[0],g[1],g[2],10,0) }
        val r = RecurrenceRule(RepeatFreq.MONTHLY_DOM,1, dayOfMonth=30)
        val n = Recurrence.nextDue(base2,r)!!
        val jn = j(n)
        assertEquals(1403, jn[0]); assertEquals(12, jn[1]); assertEquals(30, jn[2])
    }

    @Test fun monthly_nth_third_monday() {
        val baseG = Jalali.toGregorian(1405,1,1)
        val base = cal(baseG[0],baseG[1],baseG[2],9,0)
        val r = RecurrenceRule(RepeatFreq.MONTHLY_NTH,1, nth=3, weekday=Calendar.MONDAY)
        val n = Recurrence.nextDue(base,r)!!
        val jn = j(n)
        assertEquals(1405, jn[0]); assertEquals(2, jn[1])
        assertEquals(Calendar.MONDAY, calMs(n).get(Calendar.DAY_OF_WEEK))
        // should be 3rd Monday of 1405/2
        val day = Recurrence.nthWeekdayOfJalaliMonth(1405,2,3,Calendar.MONDAY)
        assertEquals(day, jn[2])
    }

    @Test fun monthly_nth_last_friday() {
        val baseG = Jalali.toGregorian(1405,1,1)
        val base = cal(baseG[0],baseG[1],baseG[2],9,0)
        val r = RecurrenceRule(RepeatFreq.MONTHLY_NTH,1, nth=5, weekday=Calendar.FRIDAY)
        val n = Recurrence.nextDue(base,r)!!
        val jn = j(n)
        assertEquals(1405, jn[0]); assertEquals(2, jn[1])
        val last = Recurrence.nthWeekdayOfJalaliMonth(1405,2,5,Calendar.FRIDAY)
        assertEquals(last, jn[2])
    }

    @Test fun skip_advances_due_without_creating_done() {
        val baseG = Jalali.toGregorian(1405,1,10)
        val base = cal(baseG[0],baseG[1],baseG[2],9,0)
        val task = Task(title="t", dueMillis=base, repeatRule=RecurrenceRule(RepeatFreq.DAILY,1).encode())
        val (next, rule) = Recurrence.skip(task)
        assertNotNull(next); assertNotNull(rule)
        assertFalse(next!!.done)
        val jn = j(next.dueMillis!!)
        assertEquals(1405, jn[0]); assertEquals(1, jn[1]); assertEquals(11, jn[2])
    }

    @Test fun end_by_count_stops() {
        val baseG = Jalali.toGregorian(1405,1,10)
        val base = cal(baseG[0],baseG[1],baseG[2],9,0)
        val t = Task(title="t", dueMillis=base, repeatRule=RecurrenceRule(RepeatFreq.DAILY,1, remaining=1).encode())
        val (next, _) = Recurrence.onComplete(t, base + 3600_000)
        assertNull(next) // remaining became 0
    }

    @Test fun end_by_date_stops() {
        val baseG = Jalali.toGregorian(1405,1,10)
        val base = cal(baseG[0],baseG[1],baseG[2],9,0)
        val endG = Jalali.toGregorian(1405,1,10)
        val end = cal(endG[0],endG[1],endG[2],23,59)
        val t = Task(title="t", dueMillis=base, repeatRule=RecurrenceRule(RepeatFreq.DAILY,1, endMillis=end).encode())
        val (next, _) = Recurrence.onComplete(t, base)
        assertNull(next)
    }

    @Test fun encode_parse_roundtrip() {
        val r = RecurrenceRule(RepeatFreq.MONTHLY_NTH,2,nth=3,weekday=Calendar.MONDAY,mode=RepeatMode.COMPLETED,endMillis=123L,remaining=5)
        val p = RecurrenceRule.parse(r.encode())
        assertEquals(r, p)
    }
}
