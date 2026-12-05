package ir.alirezaoudi.yadkar.data

/**
 * The last-write-wins rule for one tag colour, kept out of the database code so the
 * cases that used to be judgement calls are pinned by tests.
 *
 * The colour map has two shapes of value: a hex colour, and a tombstone meaning
 * "this tag has no colour". Both carry a stamp, so a clear can win over an older
 * colour and cannot be resurrected by a client that still has the old one.
 */
object TagColorMerge {

    enum class Decision {
        /** Take the incoming colour. */
        APPLY,
        /** Incoming tombstone: drop the local colour. */
        DELETE,
        /** Nothing changes — the incoming stamp lost, or it says the same thing. */
        SKIP,
    }

    /** A local row as the database sees it: `color == null` means a tombstone. */
    data class Local(val color: String?, val updatedAt: Long, val dirty: Boolean)

    /**
     * @param incomingColor normalised `#RRGGBB`, or null for a tombstone
     * @param incomingAt the server's stamp (must be > 0 to be believable)
     */
    fun decide(local: Local?, incomingColor: String?, incomingAt: Long): Decision {
        if (incomingAt <= 0L) return Decision.SKIP
        // An equal stamp loses: the local row is either the same value or a local edit that
        // is still queued to be pushed, and dropping it here would silently undo the user's tap.
        if (local != null && incomingAt <= local.updatedAt) return Decision.SKIP
        if (incomingColor == null) return if (local == null) Decision.SKIP else Decision.DELETE
        // The same colour under a newer stamp still needs applying: the stamp must advance,
        // otherwise the next pull compares against an older one and fights this row again.
        return Decision.APPLY
    }
}
