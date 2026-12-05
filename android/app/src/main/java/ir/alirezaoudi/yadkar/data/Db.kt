package ir.alirezaoudi.yadkar.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class Db(context: Context) : SQLiteOpenHelper(context, "yadkar.db", null, 5) {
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
              dirty INTEGER DEFAULT 0,
              subtasks TEXT NOT NULL DEFAULT '[]'
            )""")
        createSubtasks(db)
        db.execSQL("CREATE INDEX idx_tasks_due ON tasks(dueMillis)")
        db.execSQL("CREATE INDEX idx_tasks_done ON tasks(done)")
        db.execSQL("CREATE UNIQUE INDEX idx_tasks_server_id ON tasks(server_id)")
        db.execSQL("CREATE INDEX idx_tasks_dirty ON tasks(dirty)")
        createTagColors(db)
    }

    /** Legacy table retained only to make upgrades additive and lossless. */
    private fun createSubtasks(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS subtasks(
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              taskId INTEGER NOT NULL,
              title TEXT NOT NULL,
              done INTEGER DEFAULT 0,
              sort INTEGER DEFAULT 0
            )""")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_subtasks_task ON subtasks(taskId, sort)")
    }

    /**
     * Tag colours. One row per tag name, the colour is "#RRGGBB" and `updatedAt` is what the
     * sync engine uses for last-write-wins. `dirty=1` means "not yet pushed".
     */
    private fun createTagColors(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS tag_colors(
              tag TEXT PRIMARY KEY NOT NULL,
              color TEXT NOT NULL,
              updatedAt INTEGER NOT NULL,
              dirty INTEGER DEFAULT 0
            )""")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tag_colors_dirty ON tag_colors(dirty)")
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
        if (oldV < 4) {
            // Tag colours are a brand-new table: no existing row has a colour, and that is
            // exactly the "default appearance" the app already shows for colourless tags.
            createTagColors(db)
        }
        if (oldV < 5) {
            migrateSubtasksV5(db)
        }
    }

    /** Additive migration; legacy rows remain intact and are copied into their parent. */
    private fun migrateSubtasksV5(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE tasks ADD COLUMN subtasks TEXT NOT NULL DEFAULT '[]'")
        createSubtasks(db)
        db.rawQuery("SELECT id, taskId, title, done, sort FROM subtasks ORDER BY taskId, sort, id", null).use { c ->
            val grouped = linkedMapOf<Long, MutableList<Subtask>>()
            while (c.moveToNext()) {
                grouped.getOrPut(c.getLong(1)) { mutableListOf() }.add(Subtask(
                    id = "legacy-${c.getLong(0)}", title = c.getString(2),
                    done = c.getInt(3) == 1, sortOrder = c.getInt(4),
                ))
            }
            for ((id, items) in grouped) {
                val cv = ContentValues().apply {
                    put("subtasks", SubtaskJson.encode(items).toString())
                    put("dirty", 1)
                }
                db.update("tasks", cv, "id=?", arrayOf(id.toString()))
            }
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
        put("subtasks", SubtaskJson.encode(t.subtasks).toString())
    }

    fun insertTask(t: Task): Long {
        val cv = values(t, t.updatedAt, 1).apply { put("server_id", t.serverId) }
        return writableDatabase.insertOrThrow("tasks", null, cv)
    }

    /**
     * Local edit: stamps a monotonic updatedAt and marks the row for the next push.
     *
     * It is never allowed to go backwards past the stored value, because the server decides
     * LWW on this number and a device whose clock lags would otherwise push edits the server
     * rejects as stale.
     */
    fun updateTask(t: Task) {
        val cv = values(t, nextStamp(maxOf(t.updatedAt, currentUpdatedAt(t.id) ?: 0L)), 1)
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

    fun hardDeleteTask(id: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("subtasks", "taskId=?", arrayOf(id.toString()))
            db.delete("tasks", "id=?", arrayOf(id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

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
            subtasks = SubtaskJson.decodeString(row.getString(row.getColumnIndexOrThrow("subtasks"))),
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

    // ------------------------------------------------------------ subtasks

    /** Local checklist edit: same dirty/LWW semantics as editing the task itself. */
    fun setSubtasks(taskId: Long, subtasks: List<Subtask>) {
        val t = getTask(taskId) ?: return
        updateTask(t.copy(subtasks = subtasks))
    }

    fun subtasksOf(taskId: Long): List<Subtask> = getTask(taskId)?.subtasks ?: emptyList()

    fun deleteSubtasksOf(taskId: Long) = setSubtasks(taskId, emptyList())

    fun allTasksForBackup(): List<Task> = query("1=1", null, "id ASC")

    /** Row count after a restore, so the confirmation reports what actually landed. */
    fun countTasks(): Int =
        writableDatabase.rawQuery("SELECT COUNT(*) FROM tasks", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    // ------------------------------------------------------------ tag colours

    /** {tag: "#RRGGBB"} — only tags that actually have a colour. */
    fun tagColors(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        writableDatabase.rawQuery("SELECT tag, color FROM tag_colors ORDER BY tag", null).use { c ->
            while (c.moveToNext()) c.getString(1).takeIf { it.isNotBlank() }?.let { out[c.getString(0)] = it }
        }
        return out
    }

    /** Colour of one tag, or null when it uses the default appearance. */
    fun tagColor(tag: String): String? =
        writableDatabase.rawQuery("SELECT color FROM tag_colors WHERE tag=?", arrayOf(tag)).use { c ->
            // A tombstone (color = '') means "no colour", not "colour is the empty string".
            if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
        }

    /** Local edit by the user: stamps a clock-skew-safe updatedAt and marks the row dirty. */
    fun setTagColor(tag: String, color: String) {
        val name = tag.trim()
        if (name.isEmpty()) return
        val parsed = TagColors.parse(color) ?: return
        val prev = tagColorUpdatedAt(name) ?: 0L
        val cv = ContentValues().apply {
            put("tag", name)
            put("color", TagColors.toHex(parsed))
            put("updatedAt", nextStamp(prev))
            put("dirty", 1)
        }
        writableDatabase.insertWithOnConflict("tag_colors", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Local removal of a colour: a tombstone (color = '') so the clear can be pushed. */
    fun clearTagColor(tag: String) {
        val name = tag.trim()
        if (name.isEmpty()) return
        val prev = tagColorUpdatedAt(name) ?: 0L
        val cv = ContentValues().apply {
            put("tag", name)
            put("color", "")
            put("updatedAt", nextStamp(prev))
            put("dirty", 1)
        }
        writableDatabase.insertWithOnConflict("tag_colors", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    data class TagColorRow(val tag: String, val color: String?, val updatedAt: Long)

    fun dirtyTagColors(limit: Int = 500): List<TagColorRow> {
        val out = mutableListOf<TagColorRow>()
        writableDatabase.rawQuery(
            "SELECT tag, color, updatedAt FROM tag_colors WHERE dirty=1 ORDER BY updatedAt ASC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                out.add(TagColorRow(c.getString(0), c.getString(1)?.takeIf { it.isNotBlank() }, c.getLong(2)))
            }
        }
        return out
    }

    /**
     * Remote colour with LWW on updatedAt.
     *
     * A server tombstone (`color == null`) is stored *as* a tombstone row rather than deleted,
     * because that row is the only evidence of when the tag lost its colour: dropping it would
     * let a re-pull carrying any older colour be accepted, resurrecting a colour the user
     * removed. [tagColors] and [tagColor] already read a blank value as "no colour", so the
     * tombstone never leaks into the UI.
     *
     * Returns true when the local map changed.
     */
    fun applyRemoteTagColor(tag: String, color: String?, updatedAt: Long): Boolean {
        val name = tag.trim()
        if (name.isEmpty()) return false
        val local = writableDatabase.rawQuery(
            "SELECT color, updatedAt, dirty FROM tag_colors WHERE tag=?", arrayOf(name),
        ).use { c ->
            if (c.moveToFirst()) TagColorMerge.Local(c.getString(0), c.getLong(1), c.getInt(2) == 1) else null
        }
        val normalized = color?.let { raw ->
            TagColors.parse(raw)?.let { TagColors.toHex(it) }
        }
        return when (TagColorMerge.decide(local, normalized, updatedAt)) {
            TagColorMerge.Decision.SKIP -> false
            TagColorMerge.Decision.DELETE -> {
                val cv = ContentValues().apply {
                    put("tag", name)
                    put("color", "")
                    put("updatedAt", updatedAt)
                    put("dirty", 0)
                }
                writableDatabase.insertWithOnConflict("tag_colors", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                true
            }
            TagColorMerge.Decision.APPLY -> {
                val cv = ContentValues().apply {
                    put("tag", name)
                    put("color", normalized)
                    put("updatedAt", updatedAt)
                    put("dirty", 0)
                }
                writableDatabase.insertWithOnConflict("tag_colors", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                local?.color != normalized
            }
        }
    }

    fun clearTagColorDirty(tag: String) {
        val cv = ContentValues().apply { put("dirty", 0) }
        writableDatabase.update("tag_colors", cv, "tag=?", arrayOf(tag))
    }

    fun tagColorUpdatedAt(tag: String): Long? =
        writableDatabase.rawQuery("SELECT updatedAt FROM tag_colors WHERE tag=?", arrayOf(tag)).use { c ->
            if (c.moveToFirst()) c.getLong(0) else null
        }

    /** Used by backup restore: replace the whole colour map in one go. */
    fun replaceAllTagColors(colors: Map<String, String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("tag_colors", null, null)
            for ((tag, hex) in colors) {
                val parsed = TagColors.parse(hex) ?: continue
                val cv = ContentValues().apply {
                    put("tag", tag)
                    put("color", TagColors.toHex(parsed))
                    put("updatedAt", System.currentTimeMillis())
                    put("dirty", 1)
                }
                db.insertWithOnConflict("tag_colors", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun replaceAllTasks(tasks: List<Task>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("subtasks", null, null)
            db.delete("tasks", null, null)
            // Each insert writes the task and checklist atomically; the outer transaction
            // makes the entire restore all-or-nothing.
            for (t in tasks) insertTask(t.copy(id = 0))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
