package ir.alirezaoudi.yadkar

import ir.alirezaoudi.yadkar.data.Priority
import ir.alirezaoudi.yadkar.data.SyncJson
import ir.alirezaoudi.yadkar.data.SyncMerge
import ir.alirezaoudi.yadkar.data.Task
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM coverage for the sync mapping/merge rules — no Android, no database. */
class SyncMappingTest {

    private fun serverRow(
        id: String = "srv-1",
        title: String = "خرید نان",
        updatedAt: Long = 1_000L,
        deletedAt: Long? = null,
        priority: String = "HIGH",
        tags: JSONArray = JSONArray().put("خانه"),
    ) = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("notes", "یادداشت")
        put("dueMillis", 2_000L)
        put("hasTime", true)
        put("priority", priority)
        put("project", "کار")
        put("tags", tags)
        put("remindMillis", 1_500L)
        put("done", false)
        put("doneAt", JSONObject.NULL)
        put("pinned", true)
        put("archived", false)
        put("deletedAt", deletedAt ?: JSONObject.NULL)
        put("createdAt", 900L)
        put("updatedAt", updatedAt)
        put("repeatRule", "{\"freq\":\"DAILY\",\"n\":1}")
        put("sortOrder", 7)
    }

    @Test
    fun `server row maps every field to the local model`() {
        val t = SyncJson.fromServer(serverRow())
        assertEquals("خرید نان", t.title)
        assertEquals("یادداشت", t.notes)
        assertEquals(2_000L, t.dueMillis ?: -1L)
        assertTrue(t.hasTime)
        assertEquals(Priority.HIGH, t.priority)
        assertEquals("کار", t.project)
        assertEquals(listOf("خانه"), t.tags)
        assertEquals(1_500L, t.remindMillis ?: -1L)
        assertTrue(t.pinned)
        assertFalse(t.archived)
        assertFalse(t.deleted)
        assertEquals(900L, t.createdAt)
        assertEquals(1_000L, t.updatedAt)
        assertEquals(7, t.sortOrder)
        assertEquals("srv-1", t.serverId)
        // The local numeric id is owned by SQLite, so an unmapped row starts at zero.
        assertEquals(0L, t.id)
        assertNull(t.doneAt)
    }

    @Test
    fun `deletedAt becomes the local deleted flag`() {
        val t = SyncJson.fromServer(serverRow(deletedAt = 5_000L))
        assertTrue(t.deleted)
    }

    @Test
    fun `unknown priority falls back to NONE instead of throwing`() {
        assertEquals(Priority.NONE, SyncJson.priorityFromServer("SUPER_HIGH"))
        assertEquals(Priority.NONE, SyncJson.priorityFromServer(null))
        assertEquals(Priority.NONE, SyncJson.priorityFromServer(""))
        assertEquals(Priority.URGENT, SyncJson.priorityFromServer("urgent"))
    }

    @Test
    fun `tags arrive as an array or as a separated string`() {
        assertEquals(listOf("الف", "ب"), SyncJson.fromServer(serverRow(tags = JSONArray().put("الف").put("ب"))).tags)
        val asString = serverRow().apply { put("tags", "الف|ب") }
        assertEquals(listOf("الف", "ب"), SyncJson.fromServer(asString).tags)
    }

    @Test
    fun `local task serialises to the server contract`() {
        val local = Task(
            id = 42,
            title = "تماس",
            notes = "با مدیر",
            dueMillis = 10_000L,
            hasTime = true,
            priority = Priority.MEDIUM,
            project = "کار",
            tags = listOf("تلفن"),
            remindMillis = 9_000L,
            done = true,
            doneAt = 11_000L,
            pinned = false,
            archived = false,
            deleted = false,
            createdAt = 8_000L,
            updatedAt = 12_000L,
            repeatRule = null,
            sortOrder = 3,
        )
        val o = SyncJson.toServer(local, "uuid-abc")
        assertEquals("uuid-abc", o.getString("id"))
        assertEquals("تماس", o.getString("title"))
        assertEquals("MEDIUM", o.getString("priority"))
        assertEquals(10_000L, o.getLong("dueMillis"))
        assertEquals(9_000L, o.getLong("remindMillis"))
        assertEquals("تلفن", o.getJSONArray("tags").getString(0))
        assertEquals(12_000L, o.getLong("updatedAt"))
        assertTrue(o.isNull("deletedAt"))
        assertTrue(o.isNull("repeatRule"))
        // The local numeric id must never leak to the server as the row identity.
        assertEquals("uuid-abc", o.getString("id"))
    }

    @Test
    fun `a deleted local task is pushed as a tombstone`() {
        val local = Task(id = 1, title = "حذف‌شده", deleted = true, updatedAt = 4_000L)
        val o = SyncJson.toServer(local, "uuid-x")
        assertEquals(4_000L, o.getLong("deletedAt"))
    }

    @Test
    fun `new server id inserts`() {
        val incoming = SyncJson.fromServer(serverRow())
        assertEquals(SyncMerge.Decision.INSERT, SyncMerge.decide(null, incoming))
    }

    @Test
    fun `newer server timestamp wins`() {
        val local = Task(id = 1, title = "قدیمی", updatedAt = 100L, serverId = "srv-1")
        val incoming = SyncJson.fromServer(serverRow(updatedAt = 200L))
        assertEquals(SyncMerge.Decision.UPDATE, SyncMerge.decide(local, incoming))
    }

    @Test
    fun `older server timestamp is ignored`() {
        val local = Task(id = 1, title = "تازه‌تر", updatedAt = 500L, serverId = "srv-1")
        val incoming = SyncJson.fromServer(serverRow(updatedAt = 200L))
        assertEquals(SyncMerge.Decision.SKIP, SyncMerge.decide(local, incoming))
    }

    @Test
    fun `equal timestamps do not overwrite a local edit`() {
        val local = Task(id = 1, title = "ویرایش لوکال", updatedAt = 300L, serverId = "srv-1")
        val incoming = SyncJson.fromServer(serverRow(updatedAt = 300L))
        assertEquals(SyncMerge.Decision.SKIP, SyncMerge.decide(local, incoming))
    }

    @Test
    fun `a tombstone wins a tie so deletes are never resurrected`() {
        val local = Task(id = 1, title = "زنده", updatedAt = 300L, serverId = "srv-1")
        val incoming = SyncJson.fromServer(serverRow(updatedAt = 300L, deletedAt = 300L))
        assertEquals(SyncMerge.Decision.UPDATE, SyncMerge.decide(local, incoming))
    }

    @Test
    fun `booleans survive being sent as numbers`() {
        val row = serverRow().apply { put("hasTime", 1); put("done", 1); put("archived", 0) }
        val t = SyncJson.fromServer(row)
        assertTrue(t.hasTime)
        assertTrue(t.done)
        assertFalse(t.archived)
    }
}
