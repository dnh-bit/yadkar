package ir.alirezaoudi.yadkar.data

/**
 * Where the next pull resumes.
 *
 * The server pages with keyset pagination, so the cursor is a pair: the last
 * `updatedAt` consumed and the id of that row. The id is what lets a page end
 * inside a group of tasks that share one timestamp — a restore stamps hundreds
 * that way — without skipping the rest of the group.
 */
object SyncCursor {

    data class Next(val since: Long, val sinceId: String?)

    /**
     * The cursor to continue from, or null when this page means "stop".
     *
     * A server that sends `next` is trusted over local arithmetic, but only when it actually
     * moves; an identical cursor would make the loop spin. A server that does not (one older
     * than this feature) falls back to the newest timestamp seen, which is what the client did
     * before — and the id is dropped there, because the id belonged to the timestamp we just
     * left and keeping it would make the server skip rows below the new mark.
     */
    fun advance(current: Long, currentId: String?, next: Next?, newestInPage: Long): Next? {
        if (next != null && next.since >= 0L) {
            val moved = next.since > current || (next.since == current && next.sinceId != null && next.sinceId != currentId)
            return if (moved) next else null
        }
        if (newestInPage > current) return Next(newestInPage, null)
        return null
    }
}
