package ir.alirezaoudi.yadkar.data

import java.util.Calendar

object Stats {
    data class DayCount(val key: String, val count: Int) // key = yyyy-mm-dd Gregorian
    data class Summary(
        val total: Int,
        val done: Int,
        val overdue: Int,
        val today: Int,
        val completionRate: Int, // 0..100
        val currentStreak: Int,
        val bestStreak: Int,
    )

    private fun cal(ms: Long): Calendar = Calendar.getInstance().apply { timeInMillis = ms }
    fun dayKey(ms: Long): String {
        val c = cal(ms)
        return "%04d-%02d-%02d".format(c.get(Calendar.YEAR), c.get(Calendar.MONTH)+1, c.get(Calendar.DAY_OF_MONTH))
    }
    fun dayStart(ms: Long): Long = cal(ms).apply {
        set(Calendar.HOUR_OF_DAY,0); set(Calendar.MINUTE,0); set(Calendar.SECOND,0); set(Calendar.MILLISECOND,0)
    }.timeInMillis
    fun dayEnd(ms: Long): Long = cal(ms).apply {
        set(Calendar.HOUR_OF_DAY,23); set(Calendar.MINUTE,59); set(Calendar.SECOND,59); set(Calendar.MILLISECOND,999)
    }.timeInMillis

    /** Completion events derived from tasks' doneAt (not stored separately). */
    fun completionEvents(tasks: List<Task>): List<Long> =
        tasks.filter { it.done && it.doneAt != null && !it.deleted }.map { it.doneAt!! }

    fun completionRate(tasks: List<Task>): Int {
        val active = tasks.filter { !it.deleted && !it.archived }
        if (active.isEmpty()) return 0
        val done = active.count { it.done }
        return (done * 100) / active.size
    }

    fun streaks(completionMillis: List<Long>, nowMillis: Long = System.currentTimeMillis()): Pair<Int, Int> {
        val days = completionMillis.map { dayKey(it) }.toSet()
        if (days.isEmpty()) return 0 to 0
        // best streak by scanning sorted unique days
        val sorted = days.sorted()
        var best = 1; var curRun = 1
        for (i in 1 until sorted.size) {
            if (isNextDay(sorted[i-1], sorted[i])) curRun++ else curRun = 1
            if (curRun > best) best = curRun
        }
        // current streak: consecutive days ending today or yesterday
        var cur = 0
        var cursor = dayStart(nowMillis)
        val todayKey = dayKey(cursor)
        val yesterdayKey = dayKey(cursor - 24*60*60*1000L)
        val startKey: String? = when {
            days.contains(todayKey) -> todayKey
            days.contains(yesterdayKey) -> yesterdayKey
            else -> null
        }
        if (startKey != null) {
            var k: String = startKey
            while (days.contains(k)) {
                cur++
                k = prevDayKey(k)
            }
        }
        return cur to best
    }

    private fun prevDayKey(key: String): String {
        val p = key.split('-').map { it.toInt() }
        val c = Calendar.getInstance().apply { set(p[0], p[1]-1, p[2], 12,0,0); set(Calendar.MILLISECOND,0); add(Calendar.DAY_OF_YEAR,-1) }
        return dayKey(c.timeInMillis)
    }
    private fun isNextDay(a: String, b: String): Boolean = prevDayKey(b) == a

    /** Heatmap: last [days] days ending at now, counts by completion day. */
    fun heatmap(tasks: List<Task>, days: Int = 84, nowMillis: Long = System.currentTimeMillis()): List<DayCount> {
        val events = completionEvents(tasks)
        val counts = events.groupingBy { dayKey(it) }.eachCount()
        val out = ArrayList<DayCount>(days)
        val start = dayStart(nowMillis) - (days - 1).toLong()*24*60*60*1000L
        for (i in 0 until days) {
            val ms = start + i.toLong()*24*60*60*1000L
            val k = dayKey(ms)
            out.add(DayCount(k, counts[k] ?: 0))
        }
        return out
    }

    /** Weekly bars: last [weeks] weeks, count of completions per week (Mon-Sun buckets by calendar week start). */
    fun weeklyBars(tasks: List<Task>, weeks: Int = 8, nowMillis: Long = System.currentTimeMillis()): List<DayCount> {
        val events = completionEvents(tasks)
        val byWeek = HashMap<String, Int>()
        for (e in events) {
            val k = weekStartKey(e)
            byWeek[k] = (byWeek[k] ?: 0) + 1
        }
        // build last N weeks ending this week
        val curWeekStart = weekStart(nowMillis)
        val out = ArrayList<DayCount>(weeks)
        for (i in weeks-1 downTo 0) {
            val ms = curWeekStart - i.toLong()*7*24*60*60*1000L
            val k = dayKey(ms)
            out.add(DayCount(k, byWeek[k] ?: 0))
        }
        return out
    }

    private fun weekStart(ms: Long): Long {
        val c = cal(ms)
        c.set(Calendar.DAY_OF_WEEK, c.firstDayOfWeek)
        c.set(Calendar.HOUR_OF_DAY,0); c.set(Calendar.MINUTE,0); c.set(Calendar.SECOND,0); c.set(Calendar.MILLISECOND,0)
        return c.timeInMillis
    }
    private fun weekStartKey(ms: Long): String = dayKey(weekStart(ms))

    fun summary(tasks: List<Task>, nowMillis: Long = System.currentTimeMillis()): Summary {
        val active = tasks.filter { !it.deleted && !it.archived }
        val done = active.count { it.done }
        val overdue = active.count { !it.done && it.dueMillis != null && it.dueMillis < nowMillis }
        val todayStart = dayStart(nowMillis); val todayEnd = dayEnd(nowMillis)
        val today = active.count { !it.done && it.dueMillis != null && it.dueMillis in todayStart..todayEnd }
        val (cur, best) = streaks(completionEvents(tasks), nowMillis)
        val rate = if (active.isEmpty()) 0 else (done*100)/active.size
        return Summary(active.size, done, overdue, today, rate, cur, best)
    }
}
