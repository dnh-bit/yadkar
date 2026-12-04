package ir.alirezaoudi.yadkar.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class Db(context: Context) : SQLiteOpenHelper(context, "yadkar.db", null, 3) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE tasks(
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              title TEXT NOT NULL,
              notes TEXT DEFAULT '',
              dueMillis INTEGER,
              hasTime INTEGER DEFAULT 0,
              priority TEXT DEFAULT 'NONE',
              project TEXT DEFAULT 'Inbox',
              tags TEXT DEFAULT '',
              remindMillis INTEGER,
              done INTEGER DEFAULT 0,
              doneAt INTEGER,
              pinned INTEGER DEFAULT 0,
              archived INTEGER DEFAULT 0,
              deleted INTEGER DEFAULT 0,
              createdAt INTEGER,
              updatedAt INTEGER,
              repeatDays INTEGER DEFAULT 0,
              repeatRule TEXT,
              sortOrder INTEGER DEFAULT 0,
              server_id TEXT,
              dirty INTEGER DEFAULT 0
            )""")
        db.execSQL("""
            CREATE TABLE subtasks(
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              taskId INTEGER NOT NULL,
              title TEXT NOT NULL,
              done INTEGER DEFAULT 0,
              sort INTEGER DEFAULT 0
            )""")
        db.execSQL("CREATE INDEX idx_tasks_due ON tasks(dueMillis)")
        db.execSQL("CREATE INDEX idx_tasks_done ON tasks(done)")
        db.execSQL("CREATE UNIQUE INDEX idx_tasks_server_id ON tasks(server_id)")
        db.execSQL("CREATE INDEX idx_tasks_dirty ON tasks(dirty)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldV: Int, newV: Int) {
        if (oldV < 2) {
            db.execSQL("ALTER TABLE tasks ADD COLUMN repeatRule TEXT")
        }
        if (oldV < 3) {
            // Sync columns. Existing rows keep all their data; NULL server_id simply means
            // "not on the server yet" and is what the first push turns into a fresh UUID.
            db.execSQL("ALTER TABLE tasks ADD COLUMN server_id TEXT")
            db.execSQL("ALTER TABLE tasks ADD COLUMN dirty INTEGER DEFAULT 0")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_tasks_server_id ON tasks(server_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_tasks_dirty ON tasks(dirty)")
            // Everything written before this version has never been uploaded.
            db.execSQL("UPDATE tasks SET dirty=1")
        }
    }

    private fun values(t: Task, updatedAt: Long, dirty: Int): ContentValues = ContentValues().apply {
        put("title", t.title); put("notes", t.notes)
        put("dueMillis", t.dueMillis); put("hasTime", t.hasTime)
        put("priority", t.priority.name); put("project", t.project)
        put("tags", t.tags.joinToString("|")); put("remindMillis", t.remindMillis)
        put("done", t.done); put("doneAt", t.doneAt)
        put("pinned", t.pinned); put("archived", t.archived); put("deleted", t.deleted)
        put("createdAt", t.createdAt); put("updatedAt", updatedAt)
        put("repeatDays", t.repeatDays); put("repeatRule", t.repeatRule); put("sortOrder", t.sortOrder)
        put("dirty", dirty)
    }

    fun insertTask(t: Task): Long {
        val cv = values(t, t.updatedAt, 1).apply { put("server_id", t.serverId) }
        return writableDatabase.insert("tasks", null, cv)
    }

    /**
     * Local edit: stamps a monotonic updatedAt and marks the row for the next push.
     *
     * It is never allowed to go backwards past the stored value, because the server decides
     * LWW on this number and a device whose clock lags would otherwise push edits the server
     * rejects as stale.
     */
    fun updateTask(t: Task) {
        val cv = values(t, nextStamp(t.updatedAt), 1)
        writableDatabase.update("tasks", cv, "id=?", arrayOf(t.id.toString()))
    }

    /** Remote edit: keeps the server's updatedAt so LWW stays comparable, and clears the dirty flag. */
    fun applyRemoteTask(localId: Long, t: Task, serverId: String) {
        val cv = values(t, t.updatedAt, 0).apply { put("server_id", serverId) }
        writableDatabase.update("tasks", cv, "id=?", arrayOf(localId.toString()))
    }

    fun softDeleteTask(id: Long) = markDeleted(id, true)

    fun restoreTask(id: Long) = markDeleted(id, false)

    private fun markDeleted(id: Long, deleted: Boolean) {
        val current = currentUpdatedAt(id) ?: return
        val cv = ContentValues().apply { put("deleted", if (deleted) 1 else 0); put("updatedAt", nextStamp(current)); put("dirty", 1) }
        writableDatabase.update("tasks", cv, "id=?", arrayOf(id.toString()))
    }

    private fun currentUpdatedAt(id: Long): Long? =
        writableDatabase.rawQuery("SELECT updatedAt FROM tasks WHERE id=?", arrayOf(id.toString())).use { c ->
            if (c.moveToFirst()) c.getLong(0) else null
        }

    /** Clock-skew safe: strictly greater than [previous], and never less than "now". */
    private fun nextStamp(previous: Long): Long = maxOf(System.currentTimeMillis(), previous + 1)

    fun hardDeleteTask(id: Long) { writableDatabase.delete("tasks", "id=?", arrayOf(id.toString())) }

    fun setServerId(id: Long, serverId: String) {
        val cv = ContentValues().apply { put("server_id", serverId) }
        writableDatabase.update("tasks", cv, "id=?", arrayOf(id.toString()))
    }

    fun clearDirty(id: Long) {
        val cv = ContentValues().apply { put("dirty", 0) }
        writableDatabase.update("tasks", cv, "id=?", arrayOf(id.toString()))
    }

    fun taskByServerId(serverId: String): Task? =
        query("server_id=?", arrayOf(serverId)).firstOrNull()

    fun dirtyTasks(limit: Int = 200): List<Task> =
        query("dirty=1", null, "updatedAt ASC", limit)

    private fun cursorToTask(row: android.database.Cursor): Task {
        val tagsStr = row.getString(row.getColumnIndexOrThrow("tags")) ?: ""
        val due = if (row.isNull(row.getColumnIndexOrThrow("dueMillis"))) null else row.getLong(row.getColumnIndexOrThrow("dueMillis"))
        val remind = if (row.isNull(row.getColumnIndexOrThrow("remindMillis"))) null else row.getLong(row.getColumnIndexOrThrow("remindMillis"))
        val doneAt = if (row.isNull(row.getColumnIndexOrThrow("doneAt"))) null else row.getLong(row.getColumnIndexOrThrow("doneAt"))
        val serverIdIdx = row.getColumnIndexOrThrow("server_id")
        return Task(
            id = row.getLong(row.getColumnIndexOrThrow("id")),
            title = row.getString(row.getColumnIndexOrThrow("title")),
            notes = row.getString(row.getColumnIndexOrThrow("notes")) ?: "",
            dueMillis = due,
            hasTime = row.getInt(row.getColumnIndexOrThrow("hasTime")) == 1,
            priority = runCatching { Priority.valueOf(row.getString(row.getColumnIndexOrThrow("priority"))) }.getOrDefault(Priority.NONE),
            project = row.getString(row.getColumnIndexOrThrow("project")) ?: "Inbox",
            tags = tagsStr.split("|").filter { it.isNotBlank() },
            remindMillis = remind,
            done = row.getInt(row.getColumnIndexOrThrow("done")) == 1,
            doneAt = doneAt,
            pinned = row.getInt(row.getColumnIndexOrThrow("pinned")) == 1,
            archived = row.getInt(row.getColumnIndexOrThrow("archived")) == 1,
            deleted = row.getInt(row.getColumnIndexOrThrow("deleted")) == 1,
            createdAt = row.getLong(row.getColumnIndexOrThrow("createdAt")),
            updatedAt = row.getLong(row.getColumnIndexOrThrow("updatedAt")),
            repeatDays = row.getInt(row.getColumnIndexOrThrow("repeatDays")),
            repeatRule = row.getString(row.getColumnIndexOrThrow("repeatRule")),
            sortOrder = row.getInt(row.getColumnIndexOrThrow("sortOrder")),
            serverId = if (row.isNull(serverIdIdx)) null else row.getString(serverIdIdx),
        )
    }

    fun query(
        where: String = "deleted=0 AND archived=0",
        args: Array<String>? = null,
        orderBy: String = "pinned DESC, sortOrder, dueMillis IS NULL, dueMillis",
        limit: Int = -1,
    ): List<Task> {
        val out = mutableListOf<Task>()
        writableDatabase.query("tasks", null, where, args, null, null, orderBy, if (limit > 0) limit.toString() else null).use { c ->
            while (c.moveToNext()) out.add(cursorToTask(c))
        }
        return out
    }

    fun search(q: String, includeDone: Boolean = false): List<Task> {
        val like = "%${q.trim()}%"
        val doneClause = if (includeDone) "" else " AND done=0"
        return query(
            "deleted=0 AND archived=0$doneClause AND (title LIKE ? OR notes LIKE ? OR project LIKE ? OR tags LIKE ?)",
            arrayOf(like, like, like, like)
        )
    }

    fun getTask(id: Long): Task? =
        query("id=?", arrayOf(id.toString())).firstOrNull()

    fun allProjects(): List<String> =
        query("deleted=0").map { it.project }.distinct()

    fun addSubtask(taskId: Long, title: String): Long {
        val cv = ContentValues().apply { put("taskId", taskId); put("title", title); put("done", 0) }
        return writableDatabase.insert("subtasks", null, cv)
    }

    fun setSubtaskDone(id: Long, done: Boolean) {
        writableDatabase.execSQL("UPDATE subtasks SET done=${if (done) 1 else 0} WHERE id=$id")
    }

    fun subtasksOf(taskId: Long): List<Subtask> {
        val out = mutableListOf<Subtask>()
        writableDatabase.query("subtasks", null, "taskId=?", arrayOf(taskId.toString()), null, null, "sort").use { c ->
            while (c.moveToNext()) out.add(Subtask(
                id = c.getLong(c.getColumnIndexOrThrow("id")),
                taskId = c.getLong(c.getColumnIndexOrThrow("taskId")),
                title = c.getString(c.getColumnIndexOrThrow("title")),
                done = c.getInt(c.getColumnIndexOrThrow("done")) == 1,
                sort = c.getInt(c.getColumnIndexOrThrow("sort")),
            ))
        }
        return out
    }

    fun deleteSubtasksOf(taskId: Long) { writableDatabase.delete("subtasks", "taskId=?", arrayOf(taskId.toString())) }

    fun allTasksForBackup(): List<Task> = query("1=1", null, "id ASC")

    fun replaceAllTasks(tasks: List<Task>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("subtasks", null, null)
            db.delete("tasks", null, null)
            for (t in tasks) insertTask(t.copy(id = 0))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
