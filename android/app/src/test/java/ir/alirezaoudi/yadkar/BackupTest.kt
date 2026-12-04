package ir.alirezaoudi.yadkar

import ir.alirezaoudi.yadkar.data.*
import org.junit.Assert.*
import org.junit.Test

class BackupTest {
    @Test fun roundtrip_export_import() {
        val t = Task(
            id=5, title="خرید نان", notes="سنگک", dueMillis=1700000000000L, hasTime=true,
            priority=Priority.HIGH, project="خانه", tags=listOf("خرید","ضروری"),
            remindMillis=1699999400000L, done=false, doneAt=null, pinned=true,
            archived=false, deleted=false, createdAt=1690000000000L, updatedAt=1690001000000L,
            repeatDays=0, repeatRule=RecurrenceRule(RepeatFreq.DAILY,1).encode(), sortOrder=2
        )
        val json = Backup.exportJson(listOf(t), exportedAt=1700000000000L)
        val res = Backup.parseJson(json)
        assertEquals(Backup.SCHEMA_VERSION, res.sourceVersion)
        assertFalse(res.migrated)
        assertEquals(1, res.tasks.size)
        val r = res.tasks[0]
        assertEquals("خرید نان", r.title)
        assertEquals(Priority.HIGH, r.priority)
        assertEquals(listOf("خرید","ضروری"), r.tags)
        assertTrue(r.pinned)
        assertEquals(t.repeatRule, r.repeatRule)
        assertEquals(0L, r.id) // reassigned
    }

    @Test fun migrate_v1_missing_repeatRule_and_string_tags() {
        val v1 = """
        {
          "schemaVersion": 1,
          "tasks": [
            {
              "title":"قدیمی",
              "notes":"",
              "dueMillis":1700000000000,
              "hasTime":false,
              "priority":"MEDIUM",
              "project":"Inbox",
              "tags":"a|b",
              "remindMillis":null,
              "done":false,
              "doneAt":null,
              "pinned":false,
              "archived":false,
              "deleted":false,
              "createdAt":1690000000000,
              "updatedAt":1690000000000,
              "repeatDays":7,
              "sortOrder":0
            }
          ]
        }
        """.trimIndent()
        val res = Backup.parseJson(v1)
        assertEquals(1, res.sourceVersion)
        assertTrue(res.migrated)
        val t = res.tasks[0]
        assertEquals(listOf("a","b"), t.tags)
        assertNotNull(t.repeatRule)
        assertEquals(RepeatFreq.WEEKLY, RecurrenceRule.parse(t.repeatRule)?.freq)
    }

    @Test fun migrate_v1_no_schemaVersion_defaults_1() {
        val v1 = """{"tasks":[{"title":"t","priority":"NONE","tags":[],"repeatDays":0}]}"""
        val res = Backup.parseJson(v1)
        assertEquals(1, res.sourceVersion)
        assertEquals(1, res.tasks.size)
        assertNull(res.tasks[0].repeatRule)
    }

    @Test fun serverId_roundtrips() {
        val t = Task(id=1, title="همگام", updatedAt=5L, serverId="uuid-1")
        val back = Backup.parseJson(Backup.exportJson(listOf(t), exportedAt=6L)).tasks[0]
        assertEquals("uuid-1", back.serverId)
    }

    @Test fun old_backup_without_serverId_still_imports() {
        val v2 = """{"schemaVersion":2,"tasks":[{"title":"قدیمی","priority":"NONE","tags":[],"repeatDays":0,"updatedAt":7}]}"""
        val res = Backup.parseJson(v2)
        assertEquals(1, res.tasks.size)
        assertNull(res.tasks[0].serverId)
    }

    @Test fun import_empty_tasks() {
        val res = Backup.parseJson("""{"schemaVersion":2,"tasks":[]}""")
        assertTrue(res.tasks.isEmpty())
    }

    @Test fun tag_colors_roundtrip_through_backup() {
        val t = Task(id = 1, title = "درس")
        val json = Backup.exportJson(
            listOf(t),
            exportedAt = 7L,
            tagColors = mapOf("درس" to "#2563EB", "خراب" to "not-a-colour"),
        )
        val res = Backup.parseJson(json)
        // Only valid colours survive; an invalid entry is dropped rather than shown as black.
        assertEquals(mapOf("درس" to "#2563EB"), res.tagColors)
    }

    @Test fun old_backup_without_tagColors_imports_with_no_colours() {
        val v3 = """{"schemaVersion":3,"tasks":[{"title":"قدیمی","priority":"NONE","tags":["درس"]}]}"""
        val res = Backup.parseJson(v3)
        assertTrue(res.tagColors.isEmpty())
        assertTrue(res.migrated)
    }
}
