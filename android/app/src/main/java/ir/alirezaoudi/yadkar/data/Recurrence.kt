package ir.alirezaoudi.yadkar.data

import java.util.Calendar
import java.util.TimeZone

enum class RepeatMode { DUE, COMPLETED }
enum class RepeatFreq { DAILY, WEEKLY, MONTHLY_DOM, MONTHLY_NTH }

data class RecurrenceRule(
    val freq: RepeatFreq,
    val interval: Int = 1,
    val daysOfWeek: Set<Int> = emptySet(), // Calendar.SATURDAY..FRIDAY (1..7)
    val dayOfMonth: Int = 0,               // 1..31 for MONTHLY_DOM
    val nth: Int = 0,                      // 1..5 for MONTHLY_NTH (5=last)
    val weekday: Int = 0,                  // Calendar day for MONTHLY_NTH
    val mode: RepeatMode = RepeatMode.DUE,
    val endMillis: Long? = null,           // inclusive end date (date-only semantics)
    val remaining: Int? = null,            // null=infinite, else count of occurrences to generate
) {
    fun isEnded(): Boolean = (remaining != null && remaining <= 0) || (endMillis != null && endMillis < 0)

    fun encode(): String = buildString {
        append(freq.name)
        append(";I=").append(interval.coerceAtLeast(1))
        if (daysOfWeek.isNotEmpty()) append(";D=").append(daysOfWeek.sorted().joinToString(","))
        if (dayOfMonth > 0) append(";DOM=").append(dayOfMonth)
        if (nth > 0) append(";N=").append(nth)
        if (weekday > 0) append(";WD=").append(weekday)
        append(";M=").append(mode.name)
        if (endMillis != null) append(";E=").append(endMillis)
        if (remaining != null) append(";R=").append(remaining)
    }

    companion object {
        fun parse(s: String?): RecurrenceRule? {
            if (s.isNullOrBlank()) return null
            val parts = s.split(';').filter { it.isNotBlank() }
            if (parts.isEmpty()) return null
            val freq = runCatching { RepeatFreq.valueOf(parts[0]) }.getOrNull() ?: return null
            var interval = 1
            var days = emptySet<Int>()
            var dom = 0; var nth = 0; var wd = 0
            var mode = RepeatMode.DUE
            var end: Long? = null; var rem: Int? = null
            for (p in parts.drop(1)) {
                val kv = p.split('=', limit = 2)
                if (kv.size != 2) continue
                when (kv[0]) {
                    "I" -> interval = kv[1].toIntOrNull()?.coerceAtLeast(1) ?: 1
                    "D" -> days = kv[1].split(',').mapNotNull { it.toIntOrNull() }.filter { it in 1..7 }.toSet()
                    "DOM" -> dom = kv[1].toIntOrNull() ?: 0
                    "N" -> nth = kv[1].toIntOrNull() ?: 0
                    "WD" -> wd = kv[1].toIntOrNull() ?: 0
                    "M" -> mode = runCatching { RepeatMode.valueOf(kv[1]) }.getOrDefault(RepeatMode.DUE)
                    "E" -> end = kv[1].toLongOrNull()
                    "R" -> rem = kv[1].toIntOrNull()
                }
            }
            return RecurrenceRule(freq, interval, days, dom, nth, wd, mode, end, rem)
        }
    }
}

object Recurrence {
    /** Returns next due millis, or null if rule ended. Preserves time-of-day from [currentDueMillis]. */
    fun nextDue(currentDueMillis: Long, rule: RecurrenceRule, completedAtMillis: Long = System.currentTimeMillis()): Long? {
        if (rule.remaining != null && rule.remaining <= 0) return null
        val base = if (rule.mode == RepeatMode.COMPLETED) completedAtMillis else currentDueMillis
        val cand = when (rule.freq) {
            RepeatFreq.DAILY -> addDays(base, rule.interval.coerceAtLeast(1))
            RepeatFreq.WEEKLY -> nextWeekly(base, rule)
            RepeatFreq.MONTHLY_DOM -> nextMonthlyDom(base, rule)
            RepeatFreq.MONTHLY_NTH -> nextMonthlyNth(base, rule)
        }
        val next = if (rule.mode == RepeatMode.COMPLETED) copyTimeOfDay(cand, currentDueMillis) else cand
        if (rule.endMillis != null && startOfDay(next) > startOfDay(rule.endMillis)) return null
        return next
    }

    /** Apply completion: returns updated (nextTaskOrNull, updatedRuleOrNull). */
    fun onComplete(task: Task, completedAtMillis: Long = System.currentTimeMillis()): Pair<Task?, RecurrenceRule?> {
        val rule = RecurrenceRule.parse(task.repeatRule) ?: return null to null
        if (rule.remaining != null && rule.remaining <= 0) return null to null
        val due = task.dueMillis ?: return null to null
        val nextRule = if (rule.remaining != null) rule.copy(remaining = rule.remaining - 1) else rule
        if (nextRule.remaining != null && nextRule.remaining <= 0) return null to nextRule
        val nd = nextDue(due, rule, completedAtMillis) ?: return null to nextRule
        val remindDelta = if (task.remindMillis != null && task.dueMillis != null) task.dueMillis - task.remindMillis else null
        val nextTask = task.copy(
            id = 0,
            done = false,
            doneAt = null,
            dueMillis = nd,
            remindMillis = remindDelta?.let { nd - it },
            repeatRule = nextRule.encode(),
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
        )
        return nextTask to nextRule
    }

    fun skip(task: Task): Pair<Task?, RecurrenceRule?> {
        val rule = RecurrenceRule.parse(task.repeatRule) ?: return null to null
        val due = task.dueMillis ?: return null to null
        val nextRule = if (rule.remaining != null) rule.copy(remaining = rule.remaining - 1) else rule
        if (nextRule.remaining != null && nextRule.remaining <= 0) return null to nextRule
        val nd = nextDue(due, rule.copy(mode = RepeatMode.DUE), due) ?: return null to nextRule
        val remindDelta = if (task.remindMillis != null && task.dueMillis != null) task.dueMillis - task.remindMillis else null
        val nextTask = task.copy(
            dueMillis = nd,
            remindMillis = remindDelta?.let { nd - it },
            repeatRule = nextRule.encode(),
            updatedAt = System.currentTimeMillis(),
        )
        return nextTask to nextRule
    }

    private fun cal(ms: Long): Calendar = Calendar.getInstance().apply { timeInMillis = ms }
    private fun startOfDay(ms: Long): Long = cal(ms).apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun copyTimeOfDay(target: Long, source: Long): Long {
        val s = cal(source); val t = cal(target)
        t.set(Calendar.HOUR_OF_DAY, s.get(Calendar.HOUR_OF_DAY))
        t.set(Calendar.MINUTE, s.get(Calendar.MINUTE))
        t.set(Calendar.SECOND, s.get(Calendar.SECOND))
        t.set(Calendar.MILLISECOND, s.get(Calendar.MILLISECOND))
        return t.timeInMillis
    }

    private fun addDays(ms: Long, days: Int): Long = cal(ms).apply { add(Calendar.DAY_OF_YEAR, days) }.timeInMillis

    private fun nextWeekly(base: Long, rule: RecurrenceRule): Long {
        val days = rule.daysOfWeek.ifEmpty { setOf(cal(base).get(Calendar.DAY_OF_WEEK)) }
        val stepWeeks = rule.interval.coerceAtLeast(1)
        val c = cal(base)
        // find next day in same week window first? iterate day by day up to 8*stepWeeks weeks
        for (i in 1..(7 * stepWeeks + 7)) {
            c.add(Calendar.DAY_OF_YEAR, 1)
            val dow = c.get(Calendar.DAY_OF_WEEK)
            if (dow !in days) continue
            val weeksDiff = weeksBetween(base, c.timeInMillis)
            if (weeksDiff % stepWeeks == 0) return c.timeInMillis
        }
        // fallback: add interval weeks
        return cal(base).apply { add(Calendar.WEEK_OF_YEAR, stepWeeks) }.timeInMillis
    }

    private fun weeksBetween(a: Long, b: Long): Int {
        val ca = cal(a); ca.set(Calendar.DAY_OF_WEEK, ca.firstDayOfWeek); zeroTime(ca)
        val cb = cal(b); cb.set(Calendar.DAY_OF_WEEK, cb.firstDayOfWeek); zeroTime(cb)
        val diff = cb.timeInMillis - ca.timeInMillis
        return (diff / (7L * 24 * 60 * 60 * 1000)).toInt()
    }
    private fun zeroTime(c: Calendar) { c.set(Calendar.HOUR_OF_DAY,0); c.set(Calendar.MINUTE,0); c.set(Calendar.SECOND,0); c.set(Calendar.MILLISECOND,0) }

    private fun nextMonthlyDom(base: Long, rule: RecurrenceRule): Long {
        val b = cal(base)
        val j = Jalali.toJalali(b.get(Calendar.YEAR), b.get(Calendar.MONTH) + 1, b.get(Calendar.DAY_OF_MONTH))
        var jy = j[0]; var jm = j[1]
        val dom = (if (rule.dayOfMonth > 0) rule.dayOfMonth else j[2]).coerceAtLeast(1)
        val step = rule.interval.coerceAtLeast(1)
        for (k in 1..240) { // up to 20 years safety
            jm += step
            while (jm > 12) { jm -= 12; jy++ }
            val dim = Jalali.monthLength(jy, jm)
            val jd = dom.coerceAtMost(dim)
            val g = Jalali.toGregorian(jy, jm, jd)
            val cand = cal(base).apply { set(g[0], g[1]-1, g[2]) }
            if (startOfDay(cand.timeInMillis) > startOfDay(base)) return cand.timeInMillis
        }
        return addDays(base, 30 * step)
    }

    private fun nextMonthlyNth(base: Long, rule: RecurrenceRule): Long {
        val b = cal(base)
        val j = Jalali.toJalali(b.get(Calendar.YEAR), b.get(Calendar.MONTH) + 1, b.get(Calendar.DAY_OF_MONTH))
        var jy = j[0]; var jm = j[1]
        val nth = rule.nth.coerceIn(1, 5)
        val wd = if (rule.weekday in 1..7) rule.weekday else b.get(Calendar.DAY_OF_WEEK)
        val step = rule.interval.coerceAtLeast(1)
        for (k in 1..240) {
            jm += step
            while (jm > 12) { jm -= 12; jy++ }
            val day = nthWeekdayOfJalaliMonth(jy, jm, nth, wd) ?: continue
            val g = Jalali.toGregorian(jy, jm, day)
            val cand = cal(base).apply { set(g[0], g[1]-1, g[2]) }
            if (startOfDay(cand.timeInMillis) > startOfDay(base)) return cand.timeInMillis
        }
        return addDays(base, 30 * step)
    }

    /** nth weekday (Calendar day-of-week 1..7) in Jalali month. nth==5 means last. */
    fun nthWeekdayOfJalaliMonth(jy: Int, jm: Int, nth: Int, weekday: Int): Int? {
        val dim = Jalali.monthLength(jy, jm)
        val matches = mutableListOf<Int>()
        for (d in 1..dim) {
            val g = Jalali.toGregorian(jy, jm, d)
            val dow = cal(0).apply { set(g[0], g[1]-1, g[2], 12, 0, 0); set(Calendar.MILLISECOND, 0) }.get(Calendar.DAY_OF_WEEK)
            if (dow == weekday) matches.add(d)
        }
        if (matches.isEmpty()) return null
        return if (nth == 5) matches.last() else matches.getOrNull(nth - 1)
    }
}
