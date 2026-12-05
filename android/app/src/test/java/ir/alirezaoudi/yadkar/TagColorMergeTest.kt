package ir.alirezaoudi.yadkar

import ir.alirezaoudi.yadkar.data.TagColorMerge
import ir.alirezaoudi.yadkar.data.TagColorMerge.Decision
import ir.alirezaoudi.yadkar.data.TagColorMerge.Local
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Edge cases of the per-tag colour merge.
 *
 * The dangerous case is the tombstone: clearing a colour used to delete the local row, which
 * also deleted the timestamp that proved when it was cleared. Any later pull carrying an older
 * colour then looked like news and the removed colour came back.
 */
class TagColorMergeTest {

    @Test fun a_fresh_tag_accepts_the_incoming_colour() {
        assertEquals(Decision.APPLY, TagColorMerge.decide(null, "#2563EB", 100L))
    }

    @Test fun a_newer_colour_wins() {
        val local = Local(color = "#EF4444", updatedAt = 100L, dirty = false)
        assertEquals(Decision.APPLY, TagColorMerge.decide(local, "#2563EB", 200L))
    }

    @Test fun an_older_colour_loses() {
        val local = Local(color = "#2563EB", updatedAt = 200L, dirty = false)
        assertEquals(Decision.SKIP, TagColorMerge.decide(local, "#EF4444", 100L))
    }

    @Test fun an_equal_stamp_does_not_undo_a_queued_local_edit() {
        // The user just tapped a colour and the push has not gone out yet; the server still
        // repeats the old value with the old stamp. Dropping it would erase the tap.
        val local = Local(color = "#EF4444", updatedAt = 300L, dirty = true)
        assertEquals(Decision.SKIP, TagColorMerge.decide(local, "#2563EB", 300L))
    }

    @Test fun a_tombstone_newer_than_the_colour_removes_it() {
        val local = Local(color = "#2563EB", updatedAt = 100L, dirty = false)
        assertEquals(Decision.DELETE, TagColorMerge.decide(local, null, 200L))
    }

    @Test fun a_tombstone_for_an_unknown_tag_is_a_no_op() {
        assertEquals(Decision.SKIP, TagColorMerge.decide(null, null, 200L))
    }

    @Test fun an_older_tombstone_cannot_remove_a_newer_colour() {
        val local = Local(color = "#2563EB", updatedAt = 500L, dirty = false)
        assertEquals(Decision.SKIP, TagColorMerge.decide(local, null, 400L))
    }

    /** The clear is stamped, so a colour that predates it can never come back. */
    @Test fun after_a_clear_the_old_colour_stays_gone() {
        val cleared = Local(color = "", updatedAt = 600L, dirty = false)
        assertEquals(Decision.SKIP, TagColorMerge.decide(cleared, "#2563EB", 599L))
        assertEquals(Decision.SKIP, TagColorMerge.decide(cleared, "#2563EB", 600L))
        // Only a genuinely newer choice re-colours the tag.
        assertEquals(Decision.APPLY, TagColorMerge.decide(cleared, "#2563EB", 601L))
    }

    /** A stamp of zero or less is not a real timestamp; it must not win over anything. */
    @Test fun a_missing_stamp_is_ignored() {
        val local = Local(color = "#2563EB", updatedAt = 10L, dirty = false)
        assertEquals(Decision.SKIP, TagColorMerge.decide(local, "#EF4444", 0L))
        assertEquals(Decision.SKIP, TagColorMerge.decide(local, null, -1L))
        assertEquals(Decision.SKIP, TagColorMerge.decide(null, "#EF4444", 0L))
    }

    @Test fun the_same_colour_under_a_newer_stamp_still_advances_the_stamp() {
        // Report APPLY so the caller writes the new updatedAt; otherwise the next pull compares
        // against the stale stamp and fights the same row again.
        val local = Local(color = "#2563EB", updatedAt = 100L, dirty = false)
        assertEquals(Decision.APPLY, TagColorMerge.decide(local, "#2563EB", 200L))
    }
}
