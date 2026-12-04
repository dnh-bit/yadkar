package ir.alirezaoudi.yadkar.data

import java.util.Calendar

enum class Priority(val rank: Int) { NONE(0), LOW(1), MEDIUM(2), HIGH(3), URGENT(4) }

data class Subtask(
    val id: Long = 0,
    val taskId: Long = 0,
    val title: String,
    val done: Boolean = false,
    val sort: Int = 0,
)

data class Task(
    val id: Long = 0,
    val title: String,
    val notes: String = "",
    val dueMillis: Long? = null,       // epoch millis, null = no due
    val hasTime: Boolean = false,      // due includes time-of-day
    val priority: Priority = Priority.NONE,
    val project: String = "Inbox",
    val tags: List<String> = emptyList(),
    val remindMillis: Long? = null,    // when to notify
    val done: Boolean = false,
    val doneAt: Long? = null,
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val deleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val repeatDays: Int = 0,           // legacy simple repeat; prefer repeatRule
    val repeatRule: String? = null,    // encoded RecurrenceRule
    val sortOrder: Int = 0,
    /** Server-side UUID. Null until the row has been pushed once; never replaces [id]. */
    val serverId: String? = null,
) {
    fun recurrence(): RecurrenceRule? = RecurrenceRule.parse(repeatRule) ?: legacyRecurrence()
    private fun legacyRecurrence(): RecurrenceRule? = when (repeatDays) {
        1 -> RecurrenceRule(RepeatFreq.DAILY, 1)
        7 -> RecurrenceRule(RepeatFreq.WEEKLY, 1, daysOfWeek = emptySet())
        30 -> RecurrenceRule(RepeatFreq.MONTHLY_DOM, 1)
        else -> if (repeatDays > 1) RecurrenceRule(RepeatFreq.DAILY, repeatDays) else null
    }
    val isOverdue: Boolean
        get() = dueMillis != null && !done && dueMillis < System.currentTimeMillis()

    fun dueInJalali(): IntArray? =
        dueMillis?.let {
            val c = Calendar.getInstance().apply { timeInMillis = it }
            Jalali.toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        }
}
