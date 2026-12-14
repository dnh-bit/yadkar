package ir.alirezaoudi.yadkar

import ir.alirezaoudi.yadkar.data.Task
import ir.alirezaoudi.yadkar.reminder.*
import org.junit.Assert.*
import org.junit.Test

class NagTest {
    private val now = 10_000_000L
    private val task = Task(id = 8, title = "کار", remindMillis = now)
    private val defaults = NagSettings()
    private val fired = NagCycle(now, now, 0)

    @Test fun changingLimitCannotReviveATerminatedCycle() {
        val finished = fired.copy(sent = 4).delivered(now + 900000, defaults)
        assertNull(NagCycle.decode(finished.encode())!!.next(task, defaults.copy(limit = 10)))
    }

    @Test fun restoreLateAlarmOnlyOnceEvenAfterClockChange() {
        val restored = NagCycle.decode(fired.encode())!!
        val late = now + 8 * 3600000L
        assertEquals(late, restored.restoreAt(task, defaults, late))
        assertEquals(now + 900000, restored.restoreAt(task, defaults, now - 600000))
        assertEquals(late + 900000, restored.delivered(late, defaults).next(task, defaults))
    }

    @Test fun firstRepeatIsExtraAndDefaultsToFifteenMinutes() {
        assertEquals(NagSettings(true, 15, 5), defaults)
        assertEquals(now + 900_000L, fired.next(task, defaults))
    }

    @Test fun lateDeliveryDoesNotCauseABurst() {
        val late = fired.copy(last = now + 900_000L, sent = 1)
        for (minutes in NagSettings.intervals) {
            assertEquals(late.last + minutes * 60_000L, late.next(task, defaults.copy(minutes = minutes)))
        }
    }

    @Test fun stopOnCompletionRemovalEditOrDisabled() {
        listOf(task.copy(done = true), task.copy(deleted = true), task.copy(archived = true),
            task.copy(remindMillis = null), task.copy(remindMillis = now + 1)).forEach {
            assertNull(fired.next(it, defaults))
        }
        assertNull(fired.next(task, defaults.copy(enabled = false)))
    }

    @Test fun limitExcludesOriginalAndSurvivesRestore() {
        for (limit in listOf(3, 5, 10)) {
            val settings = defaults.copy(limit = limit)
            val last = fired.copy(sent = limit)
            assertNotNull(last.copy(sent = limit - 1).next(task, settings))
            assertEquals(last, NagCycle.decode(last.encode()))
            assertNull(last.next(task, settings))
        }
        assertNull(NagCycle.decode("bad"))
    }

    @Test fun snoozeResetsCycleAndOldDeliveryCannotFire() {
        val at = ReminderLogic.snoozeTarget(now, 10)
        val postponed = task.copy(remindMillis = at)
        val previous = fired.copy(sent = 4)
        assertNull(previous.next(postponed, defaults))
        assertFalse(previous.accepts(postponed, defaults, 5, at + 999999L))
        val reset = NagCycle(at, at, 0)
        assertTrue(reset.accepts(postponed, defaults, 1, at + 900000L))
    }

    @Test fun duplicateAndEarlyBroadcastsAreIgnored() {
        val next = fired.next(task, defaults)!!
        assertFalse(fired.accepts(task, defaults, 1, next - 1))
        assertTrue(fired.accepts(task, defaults, 1, next))
        assertFalse(fired.copy(sent = 1, last = next).accepts(task, defaults, 1, next + 900000L))
    }

    @Test fun pendingRepeatAndFinalDaySuppressOverdue() {
        assertTrue(fired.blocksOverdue(task, defaults, now + 86400000L))
        val final = fired.copy(sent = 5)
        assertTrue(final.blocksOverdue(task, defaults, now))
        assertFalse(final.blocksOverdue(task, defaults, now + 86400000L))
    }
}
