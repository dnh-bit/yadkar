package ir.alirezaoudi.yadkar

import ir.alirezaoudi.yadkar.data.SyncCursor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The pull cursor has two halves now. These cases are the ones that used to lose data:
 * a page ending inside a group of equal timestamps, and an old server that sends no cursor at all.
 */
class SyncCursorTest {

    @Test fun a_fresh_pull_starts_from_nothing() {
        val from = SyncCursor.advance(current = 0L, currentId = null, next = null, newestInPage = 0L)
        assertNull(from)
    }

    @Test fun the_server_cursor_wins_and_can_stay_inside_one_timestamp() {
        // Page ended mid-group: the timestamp did not move, only the id did.
        val from = SyncCursor.advance(
            current = 1_000L,
            currentId = "a",
            next = SyncCursor.Next(since = 1_000L, sinceId = "b"),
            newestInPage = 1_000L,
        )
        assertEquals(1_000L, from?.since)
        assertEquals("b", from?.sinceId)
    }

    @Test fun a_cursor_that_does_not_move_is_a_stop() {
        // Nothing new in this page: advancing again would loop forever.
        val from = SyncCursor.advance(
            current = 1_000L,
            currentId = "b",
            next = SyncCursor.Next(since = 1_000L, sinceId = "b"),
            newestInPage = 1_000L,
        )
        assertNull(from)
    }

    @Test fun without_a_server_cursor_it_falls_back_to_the_newest_row() {
        val from = SyncCursor.advance(current = 500L, currentId = null, next = null, newestInPage = 900L)
        assertEquals(900L, from?.since)
        // The id belonged to the old timestamp, so it must not be carried forward.
        assertNull(from?.sinceId)
    }

    @Test fun the_fallback_makes_no_progress_on_a_flat_page() {
        // Every row has the timestamp we already had: old server, no way to advance.
        assertNull(SyncCursor.advance(current = 900L, currentId = null, next = null, newestInPage = 900L))
    }
}
