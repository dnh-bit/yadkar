package ir.alirezaoudi.yadkar.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure conversion between the server's camelCase task JSON and the local [Task] model.
 *
 * Deliberately free of Android imports so it can be unit-tested on the JVM. Nothing here
 * invents ids: the local numeric id is owned by SQLite (`INTEGER AUTOINCREMENT`, also the
 * reminder requestCode) and the server id is the separate string [Task.serverId].
 */
object SyncJson {

    /** Server priority string → local enum, unknown values degrade to NONE instead of throwing. */
    fun priorityFromServer(raw: String?): Priority =
        runCatching { Priority.valueOf((raw ?: "").trim().uppercase()) }.getOrDefault(Priority.NONE)

    fun priorityToServer(p: Priority): String = p.name

    private fun numOrNull(o: JSONObject, key: String): Long? {
        if (o.isNull(key)) return null
        val v = o.opt(key) ?: return null
        return when (v) {
            is Number -> v.toLong()
            is String -> v.trim().takeIf { it.isNotEmpty() }?.toLongOrNull()
            else -> null
        }
    }

    /** The server may send booleans or 0/1; both are accepted. */
    private fun boolOf(o: JSONObject, key: String, def: Boolean = false): Boolean {
        if (o.isNull(key) || !o.has(key)) return def
        val v = o.opt(key)
        return when (v) {
            is Boolean -> v
            is Number -> v.toInt() != 0
            is String -> when (v.trim().lowercase()) {
                "1", "true", "yes" -> true
                "0", "false", "no" -> false
                else -> def
            }
            else -> def
        }
    }

    private fun tagsOf(o: JSONObject): List<String> = when {
        o.opt("tags") is JSONArray -> (o.getJSONArray("tags")).let { a ->
            (0 until a.length()).mapNotNull { i ->
                a.optString(i).trim().takeIf { it.isNotEmpty() }
            }
        }
        o.opt("tags") is String ->
            o.optString("tags").split("|", ",").map { it.trim() }.filter { it.isNotEmpty() }
        else -> emptyList()
    }

    fun subtasksToServer(subtasks: List<Subtask>): JSONArray = SubtaskJson.encode(subtasks)

    fun subtasksFromServer(o: JSONObject): List<Subtask> = SubtaskJson.decode(o.optJSONArray("subtasks"))

    /**
     * Server row → local task. [localId] is 0 for a row the device has never stored; the
     * caller assigns a fresh local id when it actually inserts.
     *
     * A non-null `deletedAt` is a tombstone, so it becomes `deleted = true`.
     */
    fun fromServer(o: JSONObject, localId: Long = 0L): Task {
        val deletedAt = numOrNull(o, "deletedAt")
        val serverId = o.optString("id", "").trim().takeIf { it.isNotEmpty() }
        return Task(
            id = localId,
            title = o.optString("title", ""),
            notes = o.optString("notes", ""),
            dueMillis = numOrNull(o, "dueMillis"),
            hasTime = boolOf(o, "hasTime"),
            priority = priorityFromServer(o.optString("priority", "NONE")),
            project = o.optString("project", "Inbox").ifBlank { "Inbox" },
            tags = tagsOf(o),
            remindMillis = numOrNull(o, "remindMillis"),
            done = boolOf(o, "done"),
            doneAt = numOrNull(o, "doneAt"),
            pinned = boolOf(o, "pinned"),
            archived = boolOf(o, "archived"),
            deleted = deletedAt != null,
            createdAt = numOrNull(o, "createdAt") ?: System.currentTimeMillis(),
            updatedAt = numOrNull(o, "updatedAt") ?: 0L,
            repeatRule = o.optString("repeatRule", "").takeIf { it.isNotBlank() },
            sortOrder = (numOrNull(o, "sortOrder") ?: 0L).toInt(),
            subtasks = subtasksFromServer(o),
            serverId = serverId,
        )
    }

    /**
     * Local task → server row. [serverId] must already exist for the task; the caller
     * persists a freshly generated UUID locally *before* pushing, so a failed request can
     * never produce a second id for the same row.
     */
    fun toServer(t: Task, serverId: String): JSONObject = JSONObject().apply {
        put("id", serverId)
        put("title", t.title)
        put("notes", t.notes)
        put("dueMillis", t.dueMillis ?: JSONObject.NULL)
        put("hasTime", t.hasTime)
        put("priority", priorityToServer(t.priority))
        put("project", t.project)
        put("tags", JSONArray(t.tags))
        put("remindMillis", t.remindMillis ?: JSONObject.NULL)
        put("done", t.done)
        put("doneAt", t.doneAt ?: JSONObject.NULL)
        put("pinned", t.pinned)
        put("archived", t.archived)
        // Tombstone: the server stores deleted_at; the local model only has a flag.
        put("deletedAt", if (t.deleted) t.updatedAt else JSONObject.NULL)
        put("createdAt", t.createdAt)
        put("updatedAt", t.updatedAt)
        put("repeatRule", t.repeatRule ?: JSONObject.NULL)
        put("sortOrder", t.sortOrder)
        // Whole array, so adding/removing/reordering a checklist item is one task update.
        put("subtasks", subtasksToServer(t.subtasks))
    }
}

/** Side-effect-free merge decisions, so the rules can be tested without a database. */
object SyncMerge {

    enum class Decision { INSERT, UPDATE, SKIP }

    /**
     * Last-write-wins on `updatedAt`. A tombstone that arrives with the same timestamp as a
     * local edit still wins, because losing a delete resurrects data the user removed.
     */
    fun decide(local: Task?, incoming: Task): Decision = when {
        local == null -> Decision.INSERT
        incoming.updatedAt > local.updatedAt -> Decision.UPDATE
        incoming.updatedAt == local.updatedAt && incoming.deleted && !local.deleted -> Decision.UPDATE
        else -> Decision.SKIP
    }
}
