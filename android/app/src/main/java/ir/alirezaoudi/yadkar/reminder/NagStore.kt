package ir.alirezaoudi.yadkar.reminder

import android.content.Context
import ir.alirezaoudi.yadkar.data.Task

/** Local occurrence state, deliberately separate from backups and the synced task. */
internal class NagStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("nag_cycles", Context.MODE_PRIVATE)

    fun get(id: Long) = NagCycle.decode(prefs.getString(id.toString(), null))
    fun put(id: Long, cycle: NagCycle) = prefs.edit().putString(id.toString(), cycle.encode()).apply()
    fun remove(id: Long) = prefs.edit().remove(id.toString()).apply()
    fun ids() = prefs.all.keys.mapNotNull { it.toLongOrNull() }
}

data class PendingReminder(val task: Task, val at: Long, val repeat: Int = 0)
