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

    @Test fun reschedule_on_boot_time_change_and_package_replaced() {
        assertTrue(ReminderLogic.shouldRescheduleOnBoot("android.intent.action.BOOT_COMPLETED"))
        assertTrue(ReminderLogic.shouldRescheduleOnBoot("android.intent.action.MY_PACKAGE_REPLACED"))
        assertTrue(ReminderLogic.shouldRescheduleOnBoot("android.intent.action.TIME_SET"))
        assertTrue(ReminderLogic.shouldRescheduleOnBoot("android.intent.action.TIMEZONE_CHANGED"))
        assertTrue(ReminderLogic.shouldRescheduleOnBoot("android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"))
        assertFalse(ReminderLogic.shouldRescheduleOnBoot("android.intent.action.BATTERY_LOW"))
        assertFalse(ReminderLogic.shouldRescheduleOnBoot(null))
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

    @Test fun upcoming_alarms_is_sorted_and_skips_dead_tasks() {
        val now = 1_000_000L
        val tasks = listOf(
            Task(id=1, title="late", remindMillis = now + 90_000),
            Task(id=2, title="soon", remindMillis = now + 30_000),
            Task(id=3, title="done", remindMillis = now + 10_000, done = true),
            Task(id=4, title="deleted", remindMillis = now + 10_000, deleted = true),
            Task(id=5, title="past", remindMillis = now - 10_000),
            Task(id=6, title="none"),
        )
        val out = ReminderLogic.upcomingAlarms(tasks, now)
        assertEquals(listOf(2L, 1L), out.map { it.id })
        assertEquals(now + 30_000, out.first().remindMillis)
    }

    @Test fun remind_at_before_due_date() {
        val due = 1_000_000_000_000L
        val now = 900_000_000_000L
        assertEquals(due - 60 * 60_000L, ReminderLogic.computeRemindAt(due, 60, false, now))
        assertEquals(due - 24 * 60 * 60_000L, ReminderLogic.computeRemindAt(due, 60 * 24, false, now))
    }

    @Test fun remind_without_due_date_uses_now() {
        val now = 1_000_000L
        assertEquals(now + 10 * 60_000L, ReminderLogic.computeRemindAt(null, 10, false, now))
        assertEquals(now + 60 * 60_000L, ReminderLogic.computeRemindAt(null, 60, true, now))
        assertNull(ReminderLogic.computeRemindAt(null, null, false, now))
    }

    @Test fun schedule_outcome_covers_past_exact_and_inexact() {
        val now = 5_000L
        assertEquals(ReminderLogic.ScheduleOutcome.PAST, ReminderLogic.outcomeFor(4_000, now, true))
        assertEquals(ReminderLogic.ScheduleOutcome.EXACT, ReminderLogic.outcomeFor(9_000, now, true))
        assertEquals(ReminderLogic.ScheduleOutcome.INEXACT, ReminderLogic.outcomeFor(9_000, now, false))
        assertEquals(ReminderLogic.ScheduleOutcome.NONE, ReminderLogic.outcomeFor(null, now, true))
    }

    @Test fun stale_alarm_is_not_fired() {
        val now = 10_000_000L
        val valid = Task(id = 1, title = "t", remindMillis = now - 1_000)
        assertTrue(ReminderLogic.shouldFire(valid, now))
        assertFalse(ReminderLogic.shouldFire(valid.copy(remindMillis = null), now))       // reminder cleared
        assertFalse(ReminderLogic.shouldFire(valid.copy(done = true), now))               // completed elsewhere
        assertFalse(ReminderLogic.shouldFire(valid.copy(deleted = true), now))            // deleted
        assertFalse(ReminderLogic.shouldFire(valid.copy(remindMillis = now + 3_600_000), now)) // rescheduled forward
        assertFalse(ReminderLogic.shouldFire(valid.copy(remindMillis = now + 5 * 60_000L), now)) // snoozed 5 minutes ahead
    }

    @Test fun notification_ids_are_stable_and_never_collide_with_test() {
        assertTrue(ReminderLogic.notificationId(1) > 0)
        assertEquals(ReminderLogic.notificationId(42), ReminderLogic.notificationId(42))
        assertEquals(ReminderLogic.TEST_NOTIFICATION_ID, ReminderLogic.notificationId(ReminderLogic.TEST_TASK_ID))
    }

    @Test fun test_reminder_is_one_minute_ahead_and_not_persisted() {
        val now = 1_700_000_000_000L
        val t = ReminderLogic.testTask(now, 1)
        assertEquals(ReminderLogic.TEST_TASK_ID, t.id)
        assertEquals(now + 60_000L, t.remindMillis)
        assertFalse(t.done)
        assertTrue(t.title.isNotBlank())
    }

    @Test fun day_key_is_stable_per_day_and_changes_at_midnight() {
        val cal = Calendar.getInstance().apply { set(2026, Calendar.NOVEMBER, 27, 23, 59, 0); set(Calendar.MILLISECOND, 0) }
        val beforeMidnight = cal.timeInMillis
        val afterMidnight = beforeMidnight + 2 * 60_000L
        assertEquals(ReminderLogic.dayKey(beforeMidnight), ReminderLogic.dayKey(beforeMidnight + 1))
        assertNotEquals(ReminderLogic.dayKey(beforeMidnight), ReminderLogic.dayKey(afterMidnight))
        assertNotEquals(ReminderLogic.nudgeStampKey(1), ReminderLogic.nudgeStampKey(2))
    }

    @Test fun relative_delay_switches_unit_by_distance() {
        val now = 1_700_000_000_000L
        val soon = ReminderLogic.relativeDelay(now + 25 * 60_000L, now)
        assertEquals(ReminderLogic.RelativeUnit.MINUTES, soon.unit)
        assertEquals(25, soon.value)

        val hours = ReminderLogic.relativeDelay(now + 5 * 3_600_000L, now)
        assertEquals(ReminderLogic.RelativeUnit.HOURS, hours.unit)
        assertEquals(5, hours.value)

        val days = ReminderLogic.relativeDelay(now + 3 * 24 * 3_600_000L, now)
        assertEquals(ReminderLogic.RelativeUnit.DAYS, days.unit)
        assertEquals(3, days.value)

        // A target in the past still reads as "1 minute", never zero or negative.
        val past = ReminderLogic.relativeDelay(now - 600_000L, now)
        assertEquals(ReminderLogic.RelativeUnit.MINUTES, past.unit)
        assertEquals(1, past.value)
    }

    /** A reminder moved into the past must cancel its alarm, not leave the old one armed. */
    @Test fun alarm_action_cancels_a_reminder_that_went_past() {
        val now = 1_700_000_000_000L
        val t = Task(title = "t", remindMillis = now - 1)
        assertEquals(ReminderLogic.AlarmAction.CANCEL, ReminderLogic.alarmAction(t, now, true))
        // Even without the exact-alarm permission, a past moment is never armed inexactly.
        assertEquals(ReminderLogic.AlarmAction.CANCEL, ReminderLogic.alarmAction(t, now, false))
    }

    @Test fun alarm_action_arms_only_a_future_reminder() {
        val now = 1_700_000_000_000L
        val future = Task(title = "t", remindMillis = now + 60_000L)
        assertEquals(ReminderLogic.AlarmAction.SCHEDULE_EXACT, ReminderLogic.alarmAction(future, now, true))
        assertEquals(ReminderLogic.AlarmAction.SCHEDULE_INEXACT, ReminderLogic.alarmAction(future, now, false))
    }

    @Test fun alarm_action_cancels_a_finished_or_deleted_task() {
        val now = 1_700_000_000_000L
        val at = now + 60_000L
        assertEquals(
            ReminderLogic.AlarmAction.CANCEL,
            ReminderLogic.alarmAction(Task(title = "t", remindMillis = at, done = true), now, true)
        )
        assertEquals(
            ReminderLogic.AlarmAction.CANCEL,
            ReminderLogic.alarmAction(Task(title = "t", remindMillis = at, deleted = true), now, true)
        )
        assertEquals(
            ReminderLogic.AlarmAction.CANCEL,
            ReminderLogic.alarmAction(Task(title = "t", remindMillis = null), now, true)
        )
    }

    /**
     * A snooze that lands in the past (device clock moved, or the app was frozen in Doze long
     * enough) must not be treated as armable; the reminder becomes overdue instead.
     */
    @Test fun a_snooze_that_lands_before_now_is_past_not_scheduled() {
        val now = 1_700_000_000_000L
        val at = ReminderLogic.snoozeTarget(now, 10)
        assertEquals(now + 600_000L, at)
        assertEquals(ReminderLogic.ScheduleOutcome.PAST, ReminderLogic.outcomeFor(at - 700_000L, now, true))
    }

    /** An archived task is out of the list, so it must not ring either. */
    @Test fun archived_tasks_are_not_armed_nudged_or_fired() {
        val now = 1_700_000_000_000L
        val arch = Task(title = "t", remindMillis = now + 60_000L, archived = true)
        assertTrue(ReminderLogic.upcomingAlarms(listOf(arch), now).isEmpty())
        assertFalse(ReminderLogic.shouldFire(arch.copy(remindMillis = now - 1), now))
        assertTrue(ReminderLogic.overdueTasks(listOf(arch.copy(remindMillis = now - 1)), now).isEmpty())
        // The same task, un-archived, is still armed.
        assertEquals(1, ReminderLogic.upcomingAlarms(listOf(arch.copy(archived = false)), now).size)
    }
}
