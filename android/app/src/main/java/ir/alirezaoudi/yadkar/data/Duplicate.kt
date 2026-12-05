package ir.alirezaoudi.yadkar.data

/**
 * Pure "duplicate this task" rules, so the UI can just persist the result.
 *
 * What a copy keeps: the editable content of the task (notes, due date, priority, project,
 * tags, recurrence, subtask titles/order). What it never keeps:
 *  - identity: `id = 0` (SQLite assigns a fresh one), `serverId = null` (the sync engine mints
 *    a new UUID on first push) and new subtask ids, so the copy is a separate row everywhere;
 *  - completion: `done = false`, `doneAt = null`;
 *  - reminders. Deliberately conservative: a copied reminder can fire the instant the copy
 *    exists (past time, or a time right next to the original notification), which the user
 *    never asked for. The UI re-arms one explicitly if it is wanted.
 */
object Duplicate {
    const val COPY_SUFFIX = " (کپی)"

    private const val MAX_TITLE = 500

    /** `"خرید نان"` → `"خرید نان (کپی)"`, trimmed. Long titles keep the suffix: the task is cut
     * (at a character boundary) so repeated duplicating still reads as a copy. */
    fun copiedTitle(title: String): String {
        val base = title.trim().ifEmpty { "بدون عنوان" }
        if (base.length + COPY_SUFFIX.length <= MAX_TITLE) return base + COPY_SUFFIX
        val room = MAX_TITLE - COPY_SUFFIX.length
        var cut = room
        if (cut > 0 && Character.isHighSurrogate(base[cut - 1])) cut-- // keep surrogate pairs whole
        return base.substring(0, cut) + COPY_SUFFIX
    }

    /** Fresh checklist identities; completion resets but content/order is preserved. */
    fun copiedSubtasks(src: List<Subtask>): List<Subtask> =
        src.map { s -> Subtask(title = s.title, done = false, sortOrder = s.sortOrder) }

    /**
     * The duplicate. [done] is forced to false — a copy is work still to do, even when the
     * source was finished. [now] stamps createdAt/updatedAt so the copy sorts as the newest row
     * and wins its first sync push.
     */
    fun task(src: Task, now: Long = System.currentTimeMillis()): Task = src.copy(
        id = 0,
        title = copiedTitle(src.title),
        remindMillis = null,
        done = false,
        doneAt = null,
        archived = false,
        deleted = false,
        createdAt = now,
        updatedAt = now,
        subtasks = copiedSubtasks(src.subtasks),
        serverId = null,
    )
}
