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

    @Test fun subtasks_roundtrip_through_backup() {
        val t = Task(
            id = 5, title = "گزارش", updatedAt = 7L,
            subtasks = listOf(
                Subtask(id = "12", title = "مقدمه", done = true, sortOrder = 1),
                Subtask(id = "11", title = "نتیجه", done = false, sortOrder = 0),
            ),
        )
        val json = Backup.exportJson(listOf(t), exportedAt = 8L)
        assertEquals(5, Backup.SCHEMA_VERSION)
        val back = Backup.parseJson(json).tasks[0]
        assertEquals(t.subtasks, back.subtasks)
    }

    @Test fun task_without_subtasks_exports_empty_array() {
        val json = Backup.taskToJson(Task(id = 1, title = "t"))
        assertTrue(json.has("subtasks"))
        assertEquals(0, json.getJSONArray("subtasks").length())
    }

    @Test fun old_backup_without_subtasks_imports_with_empty_list() {
        val v4 = """{"schemaVersion":4,"tasks":[{"title":"قدیمی","priority":"NONE","tags":[],"updatedAt":7}]}"""
        val res = Backup.parseJson(v4)
        assertEquals(1, res.tasks.size)
        assertTrue(res.tasks[0].subtasks.isEmpty())
        assertTrue(res.migrated) // v4 -> v5
    }

    @Test fun backup_subtask_content_and_missing_order_kept() {
        val v5 = """
        {"schemaVersion":5,"tasks":[{"title":"t","priority":"NONE","tags":[],"subtasks":[
          {"title":"  "},{"title":"ب"},{"title":"الف","done":true}
        ]}]}
        """.trimIndent()
        val t = Backup.parseJson(v5).tasks[0]
        assertEquals(listOf("  ", "ب", "الف"), t.subtasks.map { it.title })
        assertTrue(t.subtasks[2].done)
        assertEquals(listOf(0, 1, 2), t.subtasks.map { it.sortOrder })
    }

    /** A schema-4 backup (colours, no checklists) must restore every other field intact. */
    @Test fun schema4_backup_keeps_everything_but_checklists() {
        val v4 = """
        {"schemaVersion":4,"exportedAt":9,"tasks":[{
          "id":3,"title":"پروژه","notes":"یادداشت","dueMillis":1700000000000,"hasTime":true,
          "priority":"HIGH","project":"دانشگاه","tags":["درس","پایان‌ترم"],
          "remindMillis":1699999400000,"done":false,"pinned":true,"archived":false,
          "deleted":false,"createdAt":5,"updatedAt":6,"sortOrder":2,"serverId":"srv-4"
        }],"tagColors":{"درس":"#2563EB"}}
        """.trimIndent()
        val res = Backup.parseJson(v4)
        assertTrue(res.migrated)
        val t = res.tasks.single()
        assertEquals("پروژه", t.title)
        assertEquals("یادداشت", t.notes)
        assertEquals(1700000000000L, t.dueMillis)
        assertEquals(Priority.HIGH, t.priority)
        assertEquals("دانشگاه", t.project)
        assertEquals(listOf("درس", "پایان‌ترم"), t.tags)
        assertEquals(1699999400000L, t.remindMillis)
        assertTrue(t.pinned)
        assertEquals("srv-4", t.serverId)
        assertEquals(2, t.sortOrder)
        assertTrue(t.subtasks.isEmpty())
        assertEquals(mapOf("درس" to "#2563EB"), res.tagColors)
    }

    /** Schema 3 has no colours and no checklists: restoring it must not throw or invent data. */
    @Test fun schema3_backup_restores_with_no_colours_and_no_serverId() {
        val v3 = """
        {"schemaVersion":3,"tasks":[{
          "title":"قدیمی","notes":"","priority":"LOW","project":"خانه","tags":["قبض"],
          "deleted":false,"createdAt":1,"updatedAt":2
        }]}
        """.trimIndent()
        val res = Backup.parseJson(v3)
        assertTrue(res.migrated)
        val t = res.tasks.single()
        assertEquals("قدیمی", t.title)
        assertEquals(Priority.LOW, t.priority)
        assertEquals(listOf("قبض"), t.tags)
        assertNull(t.serverId)
        assertNull(t.dueMillis)
        assertTrue(t.subtasks.isEmpty())
        assertTrue(res.tagColors.isEmpty())
    }

    /** A backup whose schemaVersion is newer than this build must not be silently mis-read. */
    @Test fun a_future_schema_is_still_parsed_not_rejected() {
        val v9 = """
        {"schemaVersion":9,"tasks":[{"title":"آینده","priority":"NONE","tags":[],"updatedAt":3}]}
        """.trimIndent()
        val res = Backup.parseJson(v9)
        assertEquals(9, res.sourceVersion)
        assertFalse(res.migrated)
        assertEquals("آینده", res.tasks.single().title)
    }
}
