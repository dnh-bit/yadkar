package ir.alirezaoudi.yadkar.data

import android.content.Context
import java.io.File
import java.util.concurrent.TimeUnit

object AutoBackup {
    private const val PREF = "yadkar"
    private const val KEY_MODE = "auto_backup" // off/daily/weekly
    private const val KEY_LAST = "auto_backup_last"
    private const val KEEP = 5

    fun maybeRun(context: Context) {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val mode = prefs.getString(KEY_MODE, "off") ?: "off"
        val interval = when (mode) {
            "daily" -> TimeUnit.DAYS.toMillis(1)
            "weekly" -> TimeUnit.DAYS.toMillis(7)
            else -> return
        }
        val now = System.currentTimeMillis()
        val last = prefs.getLong(KEY_LAST, 0L)
        if (now - last < interval) return
        runCatching {
            val db = Db(context)
            try {
                // Subtasks are attached to their task here (Backup schema 5), so the automatic
                // snapshot is as complete as the manual export.
                val json = Backup.exportJson(db.allTasksForBackup(), now, db.tagColors())
                val dir = File(context.filesDir, "backups").apply { mkdirs() }
                File(dir, "yadkar-auto-$now.json").writeText(json, Charsets.UTF_8)
                prune(dir)
                prefs.edit().putLong(KEY_LAST, now).apply()
            } finally {
                db.close()
            }
        }
    }

    private fun prune(dir: File) {
        val files = (dir.listFiles()?.filter { it.name.startsWith("yadkar-auto-") && it.name.endsWith(".json") } ?: emptyList())
            .sortedByDescending { it.lastModified() }
        for (f in files.drop(KEEP)) runCatching { f.delete() }
    }

    fun listBackups(context: Context): List<File> {
        val dir = File(context.filesDir, "backups")
        return (dir.listFiles()?.filter { it.name.endsWith(".json") } ?: emptyList()).sortedByDescending { it.lastModified() }
    }
}
