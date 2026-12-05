package ir.alirezaoudi.yadkar

import ir.alirezaoudi.yadkar.data.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Pure JVM coverage: the same codec feeds SQLite, sync and backups. */
class SubtaskSyncTest {
    private val items = listOf(
        Subtask("uuid-a", "  مقدمه  ", true, 12),
        Subtask("uuid-b", "نتیجه", false, 3),
    )

    @Test fun roundtrip_preserves_ids_content_done_and_sortOrder() {
        val t = Task(id = 8, title = "درس", subtasks = items, remindMillis = 1500L)
        val json = SyncJson.toServer(t, "server-8")
        val a = json.getJSONArray("subtasks")
        assertEquals("uuid-a", a.getJSONObject(0).getString("id"))
        assertEquals(12, a.getJSONObject(0).getInt("sortOrder"))
        val back = SyncJson.fromServer(json)
        assertEquals(items, back.subtasks)
        assertEquals(t.remindMillis, back.remindMillis)
        assertEquals(items, SubtaskJson.decodeString(SubtaskJson.encode(items).toString()))
    }

    @Test fun old_missing_null_or_nonarray_members_are_empty() {
        for (o in listOf(JSONObject(), JSONObject().put("subtasks", JSONObject.NULL),
            JSONObject().put("subtasks", "bad"))) {
            assertTrue(SyncJson.fromServer(o).subtasks.isEmpty())
        }
        assertEquals(0, SyncJson.toServer(Task(title = "t"), "s").getJSONArray("subtasks").length())
    }

    @Test fun numeric_ids_and_legacy_order_keys_are_accepted() {
        val a = JSONArray().put(JSONObject().put("id", 42).put("title", "الف").put("done", 1).put("order", 7))
        val item = SubtaskJson.decode(a).single()
        assertEquals("42", item.id)
        assertEquals(7, item.sortOrder)
        assertTrue(item.done)
    }

    @Test fun malformed_elements_are_skipped_and_missing_ids_are_generated() {
        val a = JSONArray().put(JSONObject.NULL).put("bad").put(JSONObject().put("title", "الف"))
        val s = SubtaskJson.decode(a).single()
        assertTrue(s.id.isNotBlank())
        assertFalse(s.done)
        assertEquals(2, s.sortOrder)
    }

    @Test fun new_subtasks_have_unique_ids_and_copy_edits_preserve_them() {
        val a = Subtask(title = "a")
        val b = Subtask(title = "b")
        assertNotEquals(a.id, b.id)
        assertEquals(a.id, a.copy(done = true).id)
    }

    @Test fun duplicate_resets_identity_completion_and_all_reminders() {
        for (reminder in listOf<Long?>(null, 1L, Long.MAX_VALUE)) {
            val source = Task(id = 14, serverId = "srv", title = "گزارش", notes = "یادداشت",
                dueMillis = 99L, hasTime = true, tags = listOf("کار"), done = true, doneAt = 10L,
                remindMillis = reminder, archived = true, deleted = true, subtasks = items)
            val copy = Duplicate.task(source, now = 50L)
            assertEquals("گزارش (کپی)", copy.title)
            assertEquals(0L, copy.id) // insertTask allocates the new SQLite/reminder identity
            assertNull(copy.serverId)
            assertNull(copy.remindMillis)
            assertFalse(copy.done)
            assertNull(copy.doneAt)
            assertFalse(copy.deleted)
            assertFalse(copy.archived)
            assertEquals(50L, copy.createdAt)
            assertEquals(50L, copy.updatedAt)
            assertEquals(source.notes, copy.notes)
            assertEquals(source.dueMillis, copy.dueMillis)
            assertEquals(source.tags, copy.tags)
            assertEquals(items.map { it.title }, copy.subtasks.map { it.title })
            assertEquals(items.map { it.sortOrder }, copy.subtasks.map { it.sortOrder })
            assertTrue(copy.subtasks.none { it.done })
            assertTrue(copy.subtasks.none { c -> items.any { it.id == c.id } })
            assertEquals(copy.subtasks.size, copy.subtasks.map { it.id }.toSet().size)
            assertEquals(items, source.subtasks)
            assertTrue(source.done)
        }
    }

    @Test fun duplicate_suffix_and_progress() {
        val task = Task(title = "عنوان", subtasks = items)
        assertEquals(1 to 2, task.subtaskProgress())
        assertEquals(0 to 0, Task(title = "t").subtaskProgress())
        assertEquals("عنوان (کپی) (کپی)", Duplicate.task(Duplicate.task(task)).title)
        assertTrue(Duplicate.copiedTitle("x".repeat(600)).endsWith(" (کپی)"))
    }
}
