package ir.alirezaoudi.yadkar.data

/** Immutable snapshots: an action keeps its original targets even when the bar closes. */
class TaskSelection {
    var ids: Set<Long> = emptySet()
        private set
    val active get() = ids.isNotEmpty()

    fun toggle(id: Long) { ids = if (id in ids) ids - id else ids + id }
    fun all(visible: List<Task>) { ids = visible.mapTo(linkedSetOf()) { it.id } }
    fun retain(visible: List<Task>) {
        if (active) ids = ids.intersect(visible.map { it.id }.toSet())
    }
    fun clear() { ids = emptySet() }
}

/** A recurrence is a new local and remote row, not another edit of the server UUID. */
fun Task.nextOccurrence(now: Long): Task? {
    val rule = recurrence() ?: return null
    return Recurrence.onComplete(copy(repeatRule = rule.encode()), now).first?.copy(serverId = null)
}

fun Task.snoozed(now: Long): Task {
    if (done) return this
    val target = now + 3_600_000L
    return if (remindMillis != null) copy(remindMillis = target)
    else copy(dueMillis = target, hasTime = true, remindMillis = target)
}

fun Task.withTag(raw: String): Task {
    val tag = raw.trim()
    return if (tag.isEmpty() || tag in tags) this else copy(tags = tags + tag)
}
