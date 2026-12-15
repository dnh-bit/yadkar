package ir.alirezaoudi.yadkar.data

import android.content.Context
import android.util.Log
import ir.alirezaoudi.yadkar.reminder.ReminderScheduler
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Two-way sync with the agent server.
 *
 * Ids: the local numeric id is the source of truth on the device — it is the AUTOINCREMENT
 * primary key and the reminder requestCode — so it is never rewritten. The link to the
 * server is the separate unique `server_id` string, which is generated here (UUID) the first
 * time a row is pushed and stored locally *before* the request is attempted.
 *
 * Everything is offline-first: every entry point swallows its own failures. Losing the
 * network must never break, block or alert in the local workflow.
 */
object SyncEngine {
    private const val TAG = "SyncEngine"
    private const val PAGE = 500
    private const val THROTTLE_MS = 30_000L

    @Volatile private var running = false

    /** Cheap guard so onResume cannot fire a second sync while one is in flight. */
    fun isRunning(): Boolean = running

    /**
     * Fire-and-forget sync on a background thread. [onChanged] runs on the caller's thread
     * only when a pull actually modified local data, so the caller can refresh its lists.
     */
    fun syncAsync(ctx: Context, onChanged: (() -> Unit)? = null) {
        val app = ctx.applicationContext
        if (!AgentApi.isRegistered(app)) return
        if (AgentApi.serverUrl(app).isBlank()) return
        if (running) return
        synchronized(SyncEngine::class.java) {
            if (running) return
            running = true
        }
        Thread {
            var changed = false
            try {
                changed = runSync(app)
            } catch (t: Throwable) {
                // Offline, server down, revoked key… all of it is non-fatal by design.
                Log.d(TAG, "sync skipped: ${t.javaClass.simpleName}")
            } finally {
                running = false
                AgentApi.setLastSyncAt(app, System.currentTimeMillis())
            }
            if (changed) {
                try {
                    onChanged?.invoke()
                } catch (_: Throwable) {
                }
            }
        }.apply { isDaemon = true }.start()
    }

    /** Pull unless a sync already happened within the throttle window, then push. */
    fun syncThrottled(ctx: Context, onChanged: (() -> Unit)? = null) {
        val app = ctx.applicationContext
        val last = AgentApi.lastSyncAt(app)
        if (last > 0 && System.currentTimeMillis() - last < THROTTLE_MS) return
        syncAsync(app, onChanged)
    }

    /** Push only — used right after a local create/edit/delete. */
    fun pushAsync(ctx: Context) {
        val app = ctx.applicationContext
        // Shared post-commit path, including undo, notification actions and offline users.
        ir.alirezaoudi.yadkar.widget.HomeWidgets.request(app)
        if (!AgentApi.isRegistered(app)) return
        if (AgentApi.serverUrl(app).isBlank()) return
        Thread {
            try {
                pushOnly(app)
            } catch (_: Throwable) {
            }
        }.apply { isDaemon = true }.start()
    }

    // ---------------------------------------------------------------- pull

    private fun runSync(ctx: Context): Boolean {
        val pulled = pull(ctx)
        pushOnly(ctx)
        return pulled
    }

    /**
     * Apply the server's changes. Returns true when anything in the local database changed.
     */
    fun pull(ctx: Context): Boolean {
        val (base, key) = AgentApi.connection(ctx)
        if (base.isBlank() || key.isBlank()) return false

        var since = AgentApi.pullCursor(ctx)
        var sinceId = AgentApi.pullCursorId(ctx)
        var changedAny = false
        var guard = 0
        val db = Db(ctx)
        try {
            // Colours are small and unbounded by `since`, so they are applied once per pull
            // (first page only) and never advance the task cursor.
            var colorsApplied = false
            while (guard++ < 20) {
                val body = JSONObject().put("since", since).put("limit", PAGE)
                if (sinceId != null) body.put("since_id", sinceId)
                val resp = AgentApi.postJson(base, "/v1/sync/pull", key, body)
                if (AgentApi.connection(ctx) != (base to key)) break
                val tasks = resp.optJSONArray("tasks") ?: JSONArray()
                if (!colorsApplied) {
                    colorsApplied = true
                    if (applyIncomingTagColors(db, resp)) changedAny = true
                }
                if (tasks.length() == 0) break

                var changedThisPage = false
                for (i in 0 until tasks.length()) {
                    val o = tasks.optJSONObject(i) ?: continue
                    if (applyIncoming(ctx, db, o)) changedThisPage = true
                }
                changedAny = changedAny || changedThisPage

                // Resume from the server's own cursor when it sends one: a timestamp alone
                // cannot continue inside a group of equal timestamps, so the rest of that
                // group used to be skipped for good. The local fallback keeps working against
                // a server that predates the cursor.
                val next = resp.optJSONObject("next")?.let {
                    SyncCursor.Next(
                        since = it.optLong("since", -1L),
                        sinceId = it.optString("since_id", "").takeIf { id -> id.isNotEmpty() },
                    )
                }
                var newest = since
                if (next == null) {
                    // Old-server path: advance to the newest row we actually consumed, never to
                    // server_time, so a clock-based cursor cannot step over a row.
                    for (i in 0 until tasks.length()) {
                        val u = tasks.optJSONObject(i)?.optLong("updatedAt", 0L) ?: 0L
                        if (u > newest) newest = u
                    }
                }
                val cursor = SyncCursor.advance(since, sinceId, next, newest) ?: break
                since = cursor.since
                sinceId = cursor.sinceId
                AgentApi.setPullCursor(ctx, since)
                AgentApi.setPullCursorId(ctx, sinceId)
                if (tasks.length() < PAGE) break
            }
        } finally {
            db.close()
            if (changedAny) ir.alirezaoudi.yadkar.widget.HomeWidgets.request(ctx)
        }
        return changedAny
    }

    /**
     * Merge one server row into the local table by server_id with last-write-wins on
     * updatedAt. Returns true when the local database was modified.
     */
    private fun applyIncoming(ctx: Context, db: Db, o: JSONObject): Boolean {
        val serverId = o.optString("id", "").trim()
        if (serverId.isEmpty()) return false
        val local = db.taskByServerId(serverId)
        // Older servers omit this field entirely; do not erase a locally stored checklist.
        // An explicit [] still clears it under the existing whole-task LWW rules.
        val parsed = SyncJson.fromServer(o)
        val incoming = if (!o.has("subtasks") && local != null)
            parsed.copy(subtasks = local.subtasks) else parsed
        return when (SyncMerge.decide(local, incoming)) {
            SyncMerge.Decision.INSERT -> {
                // Fresh local numeric id; the server id travels separately.
                val newId = db.insertTask(incoming.copy(id = 0))
                db.setServerId(newId, serverId)
                db.clearDirty(newId)
                db.getTask(newId)?.let { if (!it.deleted) scheduleIfNeeded(ctx, it) }
                true
            }
            SyncMerge.Decision.UPDATE -> {
                val existing = local!!
                db.applyRemoteTask(existing.id, incoming, serverId)
                val merged = db.getTask(existing.id) ?: return false
                if (merged.deleted) {
                    ReminderScheduler.cancel(ctx, merged.id)
                    ReminderScheduler.cancelNotification(ctx, merged.id)
                } else {
                    scheduleIfNeeded(ctx, merged)
                }
                true
            }
            SyncMerge.Decision.SKIP -> false
        }
    }

    /**
     * Server colour list → local map. Accepts the versioned `tag_colors` array (preferred, it
     * carries updatedAt for LWW) and falls back to the plain `tag_color_map` object.
     * Returns true when anything changed locally.
     */
    private fun applyIncomingTagColors(db: Db, resp: JSONObject): Boolean {
        var changed = false
        val list = resp.optJSONArray("tag_colors")
        if (list != null) {
            for (i in 0 until list.length()) {
                val o = list.optJSONObject(i) ?: continue
                val tag = o.optString("tag", "").trim()
                if (tag.isEmpty()) continue
                val color = if (o.isNull("color")) null else o.optString("color", "").takeIf { it.isNotBlank() }
                val updatedAt = o.optLong("updatedAt", 0L)
                if (updatedAt <= 0L) continue
                if (db.applyRemoteTagColor(tag, color, updatedAt)) changed = true
            }
            return changed
        }
        val map = resp.optJSONObject("tag_color_map") ?: return false
        val now = System.currentTimeMillis()
        map.keys().forEach { tag ->
            val hex = map.optString(tag, "").takeIf { it.isNotBlank() }
            val color = TagColors.parse(hex)?.let { TagColors.toHex(it) }
            if (color != null && db.applyRemoteTagColor(tag, color, now)) changed = true
        }
        return changed
    }

    /** Reconcile local alarms even when an incoming edit just removed the reminder. */
    private fun scheduleIfNeeded(ctx: Context, t: Task) {
        try {
            ReminderScheduler.schedule(ctx, t)
        } catch (_: Throwable) {
        }
    }

    // ---------------------------------------------------------------- push

    /** Upload every dirty row; returns the number of rows the server accepted. */
    fun pushOnly(ctx: Context): Int {
        val (base, key) = AgentApi.connection(ctx)
        if (base.isBlank() || key.isBlank()) return 0

        val db = Db(ctx)
        var accepted = 0
        try {
            val pending = db.dirtyTasks(200)
            val colorPending = db.dirtyTagColors(500)
            if (pending.isEmpty() && colorPending.isEmpty()) return 0
            val sent = JSONArray()
            // Persist the generated server id first: a failed request must never mint a
            // second id for the same row on the next attempt.
            // Subtasks are part of the task row on the server, so they ride along in the same
            // payload — `SyncJson.toServer` writes the whole `subtasks` array for each task.
            for (t in pending) {
                val sid = t.serverId ?: UUID.randomUUID().toString()
                if (t.serverId == null) db.setServerId(t.id, sid)
                sent.put(SyncJson.toServer(t, sid))
            }
            val colors = JSONArray()
            for (c in colorPending) {
                colors.put(JSONObject().apply {
                    put("tag", c.tag)
                    // null is the server's "this tag has no colour" tombstone.
                    put("color", c.color ?: JSONObject.NULL)
                    put("updatedAt", c.updatedAt)
                })
            }
            val payload = JSONObject().put("tasks", sent)
            if (colors.length() > 0) payload.put("tag_colors", colors)
            // Deterministic per payload, so a retry of the same batch is idempotent server-side.
            val stamp = maxOf(pending.maxOfOrNull { it.updatedAt } ?: 0L, colorPending.maxOfOrNull { it.updatedAt } ?: 0L)
            val idem = "push-${pending.size}-${colorPending.size}-$stamp"
            val resp = AgentApi.postJson(base, "/v1/sync/push", key, payload, idem)
            if (AgentApi.connection(ctx) != (base to key)) return 0
            val results = resp.optJSONArray("results") ?: JSONArray()
            for (i in 0 until results.length()) {
                val r = results.optJSONObject(i) ?: continue
                val sid = r.optString("id", "")
                if (!r.optBoolean("applied", false)) continue
                db.taskByServerId(sid)?.let { db.clearDirty(it.id) }
                accepted++
            }
            // A colour the server rejected as stale is not ours to keep pushing: the pull that
            // follows this push will bring the winning value down.
            val colorResults = resp.optJSONArray("tag_color_results")
            if (colorResults != null) {
                for (i in 0 until colorResults.length()) {
                    val r = colorResults.optJSONObject(i) ?: continue
                    val tag = r.optString("tag", "")
                    if (tag.isEmpty()) continue
                    if (r.optBoolean("applied", false) || r.optString("reason", "") == "stale") {
                        db.clearTagColorDirty(tag)
                    }
                }
            }
        } finally {
            db.close()
        }
        return accepted
    }
}
