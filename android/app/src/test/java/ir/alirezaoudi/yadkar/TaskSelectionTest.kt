package ir.alirezaoudi.yadkar

import ir.alirezaoudi.yadkar.data.*
import org.junit.Assert.*
import org.junit.Test

class TaskSelectionTest {
    private val a = Task(id = 9, title = "یک")
    private val b = Task(id = 15, title = "دو", done = true)
    private val selection = TaskSelection()

    @Test fun toggleUsesIdentityNotPosition() {
        selection.toggle(a.id)
        assertEquals(setOf(9L), selection.ids)
        selection.retain(listOf(b, a.copy(title = "سه")))
        assertEquals(setOf(9L), selection.ids)
        selection.toggle(a.id)
        assertFalse(selection.active)
    }

    @Test fun selectAllNeverActsOnFilteredOutRows() {
        selection.all(listOf(a, a, b))
        assertEquals(setOf(9L, 15L), selection.ids)
        selection.retain(listOf(b))
        assertEquals(setOf(15L), selection.ids)
        selection.retain(emptyList())
        assertFalse(selection.active)
    }

    @Test fun clearingDoesNotChangeAnInFlightBatch() {
        selection.all(listOf(a, b))
        val ids = selection.ids
        selection.clear()
        assertTrue(selection.ids.isEmpty())
        assertEquals(setOf(9L, 15L), ids)
    }

    @Test fun snoozingAReminderPreservesDueAndRepeat() {
        val task = a.copy(dueMillis = 900L, remindMillis = 300L, repeatDays = 1)
        assertEquals(task.copy(remindMillis = 3601000L), task.snoozed(1000L))
    }

    @Test fun noReminderMovesDueAndAddsAlarmEvenWhenUndated() {
        val next = a.copy(dueMillis = 3601000L, hasTime = true, remindMillis = 3601000L)
        assertEquals(next, a.snoozed(1000L))
        assertEquals(next, a.copy(dueMillis = 10L).snoozed(1000L))
        assertEquals(b, b.snoozed(1000L))
    }

    @Test fun recurringCopyGetsFreshSyncIdentity() {
        val synced = a.copy(dueMillis = 10000L, serverId = "unique", repeatDays = 1)
        val next = requireNotNull(synced.nextOccurrence(10000L))
        assertNull(next.serverId)
        assertEquals(0L, next.id)
        assertTrue(next.dueMillis!! > synced.dueMillis!!)
        assertNull(b.nextOccurrence(10000L))
    }

    @Test fun tagsStayOrderedAndUnique() {
        val tagged = a.copy(tags = listOf("خانه"))
        assertEquals(tagged, tagged.withTag(" خانه "))
        assertEquals(tagged, tagged.withTag("  "))
        assertEquals(listOf("خانه", "کار"), tagged.withTag("کار").tags)
    }
}
