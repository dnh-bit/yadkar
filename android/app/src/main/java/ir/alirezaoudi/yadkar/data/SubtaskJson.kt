package ir.alirezaoudi.yadkar.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Shared lossless storage/backup/sync representation. `sortOrder` is the canonical wire key. */
object SubtaskJson {
    fun encode(items: List<Subtask>): JSONArray = JSONArray().apply {
        items.forEach { s ->
            put(JSONObject().put("id", s.id).put("title", s.title)
                .put("done", s.done).put("sortOrder", s.sortOrder))
        }
    }

    fun decodeString(json: String?): List<Subtask> =
        if (json.isNullOrBlank()) emptyList() else decode(JSONArray(json))

    fun decode(array: JSONArray?): List<Subtask> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val id = o.opt("id")?.takeUnless { it == JSONObject.NULL }?.toString()
                ?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            val done = when (val raw = o.opt("done")) {
                is Boolean -> raw
                is Number -> raw.toInt() != 0
                is String -> raw.equals("true", true) || raw == "1"
                else -> false
            }
            Subtask(id, o.optString("title", ""), done,
                o.optInt("sortOrder", o.optInt("order", o.optInt("sort", i))))
        }
    }
}
