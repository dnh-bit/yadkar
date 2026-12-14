package ir.alirezaoudi.yadkar.widget

import ir.alirezaoudi.yadkar.data.*
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class WidgetDayTest {
    private val now = Calendar.getInstance().apply { clear(); set(2026, 11, 14, 12, 0) }.timeInMillis
    private val task = Task(id = 1, title = "جلسه 1 و ۲", dueMillis = now, hasTime = true)
    private fun day(vararg tasks: Task) = WidgetDay.from(tasks.toList(), now, Digits.LATIN)

    @Test fun localDayIncludesBothEdgesOnly() {
        val start = Stats.dayStart(now)
        val end = Stats.dayEnd(now)
        val rows = day(task.copy(id = 2, dueMillis = end), task.copy(dueMillis = start),
            task.copy(dueMillis = start - 1), task.copy(dueMillis = end + 1),
            task.copy(dueMillis = null, remindMillis = now))
        assertEquals(listOf(1L, 2L), rows.rows.map { it.task.id })
    }
    @Test fun pinnedThenDueThenDescendingPriority() {
        val model = day(task, task.copy(id = 2, priority = Priority.URGENT),
            task.copy(id = 3, pinned = true, dueMillis = now + 1), task.copy(id = 4, dueMillis = now - 1))
        assertEquals(listOf(3L, 4L, 2L, 1L), model.rows.map { it.task.id })
    }
    @Test fun hiddenTasksNeverAffectProgress() {
        val model = day(task, task.copy(archived = true), task.copy(deleted = true, done = true),
            task.copy(id = 3, done = true, doneAt = now), task.copy(id = 4, done = true, dueMillis = null, doneAt = now))
        assertEquals(2, model.total)
        assertEquals(1, model.done)
        assertEquals(1, model.rows.size)
        assertEquals(50, model.percent)
    }
    @Test fun overdueUsesTheSameStrictBoundaryAsToday() {
        assertTrue(day(task.copy(dueMillis = now - 1)).rows.single().overdue)
        assertFalse(day(task).rows.single().overdue)
        assertFalse(day(task.copy(dueMillis = now + 1, remindMillis = now - 1)).rows.single().overdue)
    }
    @Test fun emptyAndFinishedAreDistinct() {
        assertTrue(day().rows.isEmpty())
        assertEquals(0, day().percent)
        val finished = day(task.copy(done = true))
        assertTrue(finished.rows.isEmpty())
        assertEquals(100, finished.percent)
    }
    @Test fun timePrefersDueAndFallsBackToReminder() {
        assertEquals("12:00", day(task.copy(remindMillis = now - 60000)).rows.single().time)
        assertEquals("11:59", day(task.copy(hasTime = false, remindMillis = now - 60000)).rows.single().time)
        assertNull(day(task.copy(hasTime = false)).rows.single().time)
    }
    @Test fun digitsChangeWithoutRewritingTitles() {
        val fa = WidgetDay.from(listOf(task), now, Digits.PERSIAN)
        assertEquals("۱۲:۰۰", fa.rows.single().time)
        assertEquals(task.title, fa.rows.single().task.title)
        assertEquals(day(task).date, Digits.LATIN.format(fa.date))
        assertTrue(fa.date.any { it in '۰'..'۹' })
    }
    @Test fun rolloverIsNextLocalMidnight() {
        assertEquals(Stats.dayEnd(now) + 1, WidgetDay.nextMidnight(now))
    }
}
