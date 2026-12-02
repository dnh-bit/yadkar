package ir.alirezaoudi.yadkar

import ir.alirezaoudi.yadkar.data.Task
import ir.alirezaoudi.yadkar.reminder.ReminderLogic
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class ReminderLogicTest {
    @Test fun exact_alarm_gate_by_sdk() {
        assertTrue(ReminderLogic.canScheduleExact(30, false))
        assertFalse(ReminderLogic.canScheduleExact(31, false))
        assertTrue(ReminderLogic.canScheduleExact(34, true))
    }

    @Test fun reschedule_on_boot_and_package_replaced() {
        assertTrue(ReminderLogic.shouldRescheduleOnBoot("android.intent.action.BOOT_COMPLETED"))
        assertTrue(ReminderLogic.shouldRescheduleOnBoot("android.intent.action.MY_PACKAGE_REPLACED"))
        assertFalse(ReminderLogic.shouldRescheduleOnBoot("android.intent.action.TIME_SET"))
    }

    @Test fun snooze_target_adds_minutes() {
        val now = 1_700_000_000_000L
        assertEquals(now + 10*60_000L, ReminderLogic.snoozeTarget(now, 10))
        assertEquals(now + 60_000L, ReminderLogic.snoozeTarget(now, 0)) // coerced to >=1
    }

    @Test fun overdue_nudge_is_next_9am() {
        val cal = Calendar.getInstance().apply { set(2026, Calendar.NOVEMBER, 27, 15, 0, 0); set(Calendar.MILLISECOND,0) }
        val nudge = ReminderLogic.overdueNudgeAt(cal.timeInMillis, 9, 0)
        val n = Calendar.getInstance().apply { timeInMillis = nudge }
        assertEquals(28, n.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, n.get(Calendar.HOUR_OF_DAY))
    }

    @Test fun overdue_detection() {
        val now = 1_700_000_000_000L
        val t = Task(title="t", remindMillis=now-1000)
        assertTrue(ReminderLogic.isOverdueUnnotified(t, now))
        assertFalse(ReminderLogic.isOverdueUnnotified(t.copy(done=true), now))
        assertFalse(ReminderLogic.isOverdueUnnotified(t.copy(remindMillis=now+1000), now))
    }

    @Test fun reschedule_filter_selects_future_undone() {
        val now = 1_700_000_000_000L
        val tasks = listOf(
            Task(id=1,title="a", remindMillis=now+10_000),
            Task(id=2,title="b", remindMillis=now-10_000),
            Task(id=3,title="c", remindMillis=now+10_000, done=true),
            Task(id=4,title="d", remindMillis=null),
        )
        val out = ReminderLogic.tasksToReschedule(tasks, now)
        assertEquals(listOf(1L), out.map { it.id })
    }
}
