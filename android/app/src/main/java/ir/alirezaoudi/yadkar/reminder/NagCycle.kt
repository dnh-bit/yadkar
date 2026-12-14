package ir.alirezaoudi.yadkar.reminder

import android.content.Context
import ir.alirezaoudi.yadkar.data.Task

/** Limit counts additional alerts, never the original. No task or sync fields are used. */
data class NagSettings(val enabled: Boolean = true, val minutes: Int = 15, val limit: Int = 5) {
    fun save(ctx: Context) {
        ctx.getSharedPreferences("yadkar", Context.MODE_PRIVATE).edit()
            .putBoolean("nag_enabled", enabled).putInt("nag_minutes", minutes).putInt("nag_limit", limit).apply()
    }

    companion object {
        val intervals = listOf(5, 10, 15, 30, 60)
        val limits = listOf(3, 5, 10)
        fun load(ctx: Context): NagSettings {
            val prefs = ctx.getSharedPreferences("yadkar", Context.MODE_PRIVATE)
            return NagSettings(prefs.getBoolean("nag_enabled", true),
                prefs.getInt("nag_minutes", 15).takeIf { it in intervals } ?: 15,
                prefs.getInt("nag_limit", 5).takeIf { it in limits } ?: 5)
        }
    }
}

/** Keyed by local row id. The reminder instant identifies the occurrence; title edits keep it. */
data class NagCycle(val original: Long, val last: Long, val sent: Int, val closed: Boolean = false) {
    fun matches(task: Task) = !task.done && !task.deleted && !task.archived && task.remindMillis == original

    fun next(task: Task, settings: NagSettings): Long? {
        if (closed || !matches(task) || !settings.enabled || sent >= settings.limit) return null
        return last + settings.minutes * 60_000L
    }

    // A missed repeat is due immediately, not once for each missed interval.
    fun restoreAt(task: Task, settings: NagSettings, now: Long) = next(task, settings)?.coerceAtLeast(now)

    fun delivered(now: Long, settings: NagSettings) =
        copy(last = now, sent = sent + 1, closed = sent + 1 >= settings.limit)

    fun accepts(task: Task, settings: NagSettings, number: Int, now: Long): Boolean =
        number == sent + 1 && next(task, settings)?.let { it <= now } == true

    fun blocksOverdue(task: Task, settings: NagSettings, now: Long): Boolean = matches(task) &&
        (next(task, settings) != null || ReminderLogic.dayKey(last) == ReminderLogic.dayKey(now))

    fun encode() = "$original:$last:$sent:$closed"
    companion object {
        fun decode(value: String?): NagCycle? {
            val parts = value?.split(':') ?: return null
            if (parts.size != 4) return null
            return NagCycle(parts[0].toLongOrNull() ?: return null, parts[1].toLongOrNull() ?: return null,
                parts[2].toIntOrNull()?.takeIf { it in 0..10 } ?: return null,
                parts[3].toBooleanStrictOrNull() ?: return null)
        }
    }
}
