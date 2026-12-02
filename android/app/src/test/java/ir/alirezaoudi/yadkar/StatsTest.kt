package ir.alirezaoudi.yadkar

import ir.alirezaoudi.yadkar.data.Stats
import ir.alirezaoudi.yadkar.data.Task
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class StatsTest {
    private fun day(y:Int,m:Int,d:Int,hh:Int=12): Long = Calendar.getInstance().apply {
        set(y,m-1,d,hh,0,0); set(Calendar.MILLISECOND,0)
    }.timeInMillis

    @Test fun completion_rate() {
        val tasks = listOf(
            Task(title="a", done=true, doneAt=day(2026,11,27)),
            Task(title="b", done=false),
            Task(title="c", done=true, doneAt=day(2026,11,26)),
            Task(title="d", done=false, deleted=true),
        )
        assertEquals(66, Stats.completionRate(tasks)) // 2/3 active done -> 66
    }

    @Test fun streaks_current_and_best() {
        val now = day(2026,11,27,10)
        val events = listOf(
            day(2026,11,27), day(2026,11,26), day(2026,11,25), // current 3
            day(2026,11,20), day(2026,11,19), day(2026,11,18), day(2026,11,17) // best 4
        )
        val (cur, best) = Stats.streaks(events, now)
        assertEquals(3, cur)
        assertEquals(4, best)
    }

    @Test fun streaks_count_yesterday_if_today_missing() {
        val now = day(2026,11,27,10)
        val events = listOf(day(2026,11,26), day(2026,11,25))
        val (cur, _) = Stats.streaks(events, now)
        assertEquals(2, cur)
    }

    @Test fun heatmap_length_and_counts() {
        val now = day(2026,11,27,10)
        val tasks = listOf(
            Task(title="a", done=true, doneAt=day(2026,11,27)),
            Task(title="b", done=true, doneAt=day(2026,11,27,15)),
            Task(title="c", done=true, doneAt=day(2026,11,25)),
        )
        val h = Stats.heatmap(tasks, days=7, nowMillis=now)
        assertEquals(7, h.size)
        assertEquals(2, h.last().count) // today
        assertEquals(1, h[h.size-3].count) // 2 days ago
    }

    @Test fun weekly_bars_length() {
        val now = day(2026,11,27,10)
        val w = Stats.weeklyBars(emptyList(), weeks=8, nowMillis=now)
        assertEquals(8, w.size)
    }

    @Test fun summary_fields() {
        val now = day(2026,11,27,10)
        val tasks = listOf(
            Task(title="a", done=true, doneAt=day(2026,11,27), dueMillis=day(2026,11,27)),
            Task(title="b", done=false, dueMillis=day(2026,11,27,20)),
            Task(title="c", done=false, dueMillis=day(2026,11,20)), // overdue
        )
        val s = Stats.summary(tasks, now)
        assertEquals(3, s.total)
        assertEquals(1, s.done)
        assertEquals(1, s.overdue)
        assertEquals(1, s.today)
        assertEquals(33, s.completionRate)
        assertTrue(s.currentStreak >= 1)
    }
}
