package ir.alirezaoudi.yadkar.data

import org.json.JSONArray
import org.json.JSONObject

object Backup {
    const val SCHEMA_VERSION = 5

    fun exportJson(
        tasks: List<Task>,
        exportedAt: Long = System.currentTimeMillis(),
        tagColors: Map<String, String> = emptyMap(),
    ): String {
        val root = JSONObject()
        root.put("schemaVersion", SCHEMA_VERSION)
        root.put("exportedAt", exportedAt)
        root.put("app", "yadkar")
        val arr = JSONArray()
        for (t in tasks) arr.put(taskToJson(t))
        root.put("tasks", arr)
        // Schema 4. Tag colours are a separate map, so an older backup simply has no colours.
        val colors = JSONObject()
        for ((tag, hex) in tagColors) {
            TagColors.parse(hex)?.let { colors.put(tag, TagColors.toHex(it)) }
        }
        root.put("tagColors", colors)
        return root.toString(2)
    }

    fun taskToJson(t: Task): JSONObject = JSONObject().apply {
        put("id", t.id)
        put("title", t.title)
        put("notes", t.notes)
        put("dueMillis", t.dueMillis ?: JSONObject.NULL)
        put("hasTime", t.hasTime)
        put("priority", t.priority.name)
        put("project", t.project)
        put("tags", JSONArray(t.tags))
        put("remindMillis", t.remindMillis ?: JSONObject.NULL)
        put("done", t.done)
        put("doneAt", t.doneAt ?: JSONObject.NULL)
        put("pinned", t.pinned)
        put("archived", t.archived)
        put("deleted", t.deleted)
        put("createdAt", t.createdAt)
        put("updatedAt", t.updatedAt)
        put("repeatDays", t.repeatDays)
        put("repeatRule", t.repeatRule ?: JSONObject.NULL)
        put("sortOrder", t.sortOrder)
        // Schema 3. Absent in older backups -> null, which just means "push as new".
        put("serverId", t.serverId ?: JSONObject.NULL)
        // Schema 5. Subtasks live inside their task; an empty list keeps the shape stable.
        put("subtasks", subtaskArray(t.subtasks))
    }

    /**
     * Subtasks in backup shape: `[{id, title, done, order}]`. Ids are the local per-task ids;
     * import keeps them, which is what makes a restored checklist (and a later sync round-trip)
     * stable.
     */
    private fun subtaskArray(subtasks: List<Subtask>): JSONArray = SubtaskJson.encode(subtasks)

    data class ImportResult(
        val tasks: List<Task>,
        val sourceVersion: Int,
        val migrated: Boolean,
        val tagColors: Map<String, String> = emptyMap(),
    )

    fun parseJson(json: String): ImportResult {
        val root = JSONObject(json)
        val srcVersion = root.optInt("schemaVersion", 1)
        val arr = root.optJSONArray("tasks") ?: JSONArray()
        val tasks = mutableListOf<Task>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            tasks.add(taskFromJson(o, srcVersion))
        }
        val colors = mutableMapOf<String, String>()
        val colorObj = root.opt("tagColors")
        if (colorObj is JSONObject) {
            colorObj.keys().forEach { tag ->
                val hex = colorObj.optString(tag, "")
                TagColors.parse(hex)?.let { colors[tag] = TagColors.toHex(it) }
            }
        }
        val migrated = srcVersion < SCHEMA_VERSION
        return ImportResult(tasks, srcVersion, migrated, colors)
    }

    /**
     * The `subtasks` member of one backup task. Missing for schema < 5 → empty list, so an old
     * backup restores exactly as before (no checklist), never an error.
     */
    private fun subtasksFromJson(o: JSONObject): List<Subtask> = SubtaskJson.decode(o.optJSONArray("subtasks"))

    fun taskFromJson(o: JSONObject, srcVersion: Int): Task {
        // v1 migration: may lack repeatRule, may have tags as string
        val tags: List<String> = when {
            o.opt("tags") is JSONArray -> {
                val a = o.getJSONArray("tags")
                (0 until a.length()).mapNotNull { a.optString(it).takeIf { s -> s.isNotBlank() } }
            }
            o.opt("tags") is String -> o.optString("tags").split("|", ",").map { it.trim() }.filter { it.isNotEmpty() }
            else -> emptyList()
        }
        val repeatRule = if (o.isNull("repeatRule")) null else o.optString("repeatRule", null)?.takeIf { it.isNotBlank() }
        val repeatDays = o.optInt("repeatDays", 0)
        val priority = runCatching { Priority.valueOf(o.optString("priority", "NONE")) }.getOrDefault(Priority.NONE)
        return Task(
            id = 0, // re-assigned on import
            title = o.optString("title", ""),
            notes = o.optString("notes", ""),
            dueMillis = if (o.isNull("dueMillis")) null else o.optLong("dueMillis"),
            hasTime = o.optBoolean("hasTime", false),
            priority = priority,
            project = o.optString("project", "Inbox").ifBlank { "Inbox" },
            tags = tags,
            remindMillis = if (o.isNull("remindMillis")) null else o.optLong("remindMillis"),
            done = o.optBoolean("done", false),
            doneAt = if (o.isNull("doneAt")) null else o.optLong("doneAt"),
            pinned = o.optBoolean("pinned", false),
            archived = o.optBoolean("archived", false),
            deleted = o.optBoolean("deleted", false),
            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
            repeatDays = repeatDays,
            repeatRule = repeatRule ?: migrateLegacyRepeat(repeatDays),
            sortOrder = o.optInt("sortOrder", 0),
            subtasks = subtasksFromJson(o),
            serverId = if (o.isNull("serverId")) null else o.optString("serverId", null)?.takeIf { it.isNotBlank() },
        )
    }

    private fun migrateLegacyRepeat(repeatDays: Int): String? = when (repeatDays) {
        1 -> RecurrenceRule(RepeatFreq.DAILY,1).encode()
        7 -> RecurrenceRule(RepeatFreq.WEEKLY,1).encode()
        30 -> RecurrenceRule(RepeatFreq.MONTHLY_DOM,1).encode()
        else -> if (repeatDays > 1) RecurrenceRule(RepeatFreq.DAILY, repeatDays).encode() else null
    }
}
