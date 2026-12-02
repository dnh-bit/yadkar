package ir.alirezaoudi.yadkar

import ir.alirezaoudi.yadkar.data.*
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class RecurrenceDstTest {
    private fun withTz(tz: String, block: () -> Unit) {
        val old = TimeZone.getDefault()
        try { TimeZone.setDefault(TimeZone.getTimeZone(tz)); block() } finally { TimeZone.setDefault(old) }
    }

    private fun cal(tz: String, y:Int,m:Int,d:Int,hh:Int,mm:Int): Long {
        val c = Calendar.getInstance(TimeZone.getTimeZone(tz))
        c.set(y,m-1,d,hh,mm,0); c.set(Calendar.MILLISECOND,0)
        return c.timeInMillis
    }

    @Test fun daily_across_us_spring_forward_preserves_wall_time() = withTz("America/New_York") {
        // 2026-03-08 02:00 jumps forward in US. Due at 09:30 local.
        val due = cal("America/New_York", 2026,3,8,9,30)
        val r = RecurrenceRule(RepeatFreq.DAILY,1, mode=RepeatMode.DUE)
        val n = Recurrence.nextDue(due, r)!!
        val c = Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply { timeInMillis = n }
        assertEquals(9, c.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, c.get(Calendar.MINUTE))
        assertEquals(9, c.get(Calendar.DAY_OF_MONTH))
    }

    @Test fun daily_across_us_fall_back_preserves_wall_time() = withTz("America/New_York") {
        val due = cal("America/New_York", 2026,11,1,9,30)
        val r = RecurrenceRule(RepeatFreq.DAILY,1, mode=RepeatMode.DUE)
        val n = Recurrence.nextDue(due, r)!!
        val c = Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply { timeInMillis = n }
        assertEquals(9, c.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, c.get(Calendar.MINUTE))
        assertEquals(2, c.get(Calendar.DAY_OF_MONTH))
    }

    @Test fun weekly_across_dst_preserves_wall_time() = withTz("America/New_York") {
        val due = cal("America/New_York", 2026,3,1,8,0) // Sunday
        val r = RecurrenceRule(RepeatFreq.WEEKLY,1, daysOfWeek=setOf(Calendar.SUNDAY))
        val n = Recurrence.nextDue(due, r)!!
        val c = Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply { timeInMillis = n }
        assertEquals(Calendar.SUNDAY, c.get(Calendar.DAY_OF_WEEK))
        assertEquals(8, c.get(Calendar.HOUR_OF_DAY))
    }

    @Test fun completed_mode_keeps_original_due_time_across_dst() = withTz("America/New_York") {
        val due = cal("America/New_York", 2026,3,8,9,30)
        val completed = cal("America/New_York", 2026,3,8,20,0)
        val r = RecurrenceRule(RepeatFreq.DAILY,1, mode=RepeatMode.COMPLETED)
        val n = Recurrence.nextDue(due, r, completed)!!
        val c = Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply { timeInMillis = n }
        assertEquals(9, c.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, c.get(Calendar.MINUTE))
    }
}
