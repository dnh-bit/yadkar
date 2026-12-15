package ir.alirezaoudi.yadkar.data

import android.content.Context
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

object AgentApi {
    private const val PREFS = "yadkar"
    private const val K_URL = "agent_server_url"
    private const val K_KEY = "agent_api_key"
    private const val K_KEY_ID = "agent_api_key_id"
    private const val K_USER = "agent_user_id"
    private const val K_DEVICE = "agent_device_id"
    private const val K_PREFIX = "agent_key_prefix"

    /** Sync bookkeeping kept next to the registration data. */
    private const val K_PULL_CURSOR = "sync_pull_cursor"
    private const val K_PULL_CURSOR_ID = "sync_pull_cursor_id"
    private const val K_LAST_SYNC = "sync_last_run"

    data class BootstrapResult(val apiKey: String, val keyId: String, val userId: String, val deviceId: String, val prefix: String)

    fun serverUrl(ctx: Context): String = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_URL, "") ?: ""
    /** Apply only an explicit save/registration, never a change to the draft. */
    @Synchronized internal fun selectServer(ctx: Context, server: AgentServer) {
        val edit = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (AgentServer.stored(serverUrl(ctx)).url != server.url) {
            // Credentials and incremental cursors belong to the previous endpoint only.
            edit.remove(K_KEY).remove(K_KEY_ID).remove(K_PREFIX).remove(K_USER).remove(K_DEVICE)
                .remove(K_PULL_CURSOR).remove(K_PULL_CURSOR_ID).remove(K_LAST_SYNC)
        }
        edit.putString(K_URL, server.url).apply()
    }

    @Synchronized internal fun connection(ctx: Context) = serverUrl(ctx) to apiKey(ctx)
    fun apiKey(ctx: Context): String = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_KEY, "") ?: ""
    fun keyId(ctx: Context): String = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_KEY_ID, "") ?: ""
    fun prefix(ctx: Context): String = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_PREFIX, "") ?: ""
    fun isRegistered(ctx: Context): Boolean = apiKey(ctx).isNotBlank()

    @Synchronized fun saveKey(ctx: Context, base: String, r: BootstrapResult): Boolean {
        if (serverUrl(ctx) != base) return false
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(K_KEY, r.apiKey)
            .putString(K_KEY_ID, r.keyId)
            .putString(K_USER, r.userId)
            .putString(K_DEVICE, r.deviceId)
            .putString(K_PREFIX, r.prefix)
            .apply()
        return true
    }

    fun clearKey(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(K_KEY).remove(K_KEY_ID).remove(K_PREFIX).apply()
    }

    /** Server timestamp already pulled. 0 = never synced, so pull from the beginning. */
    fun pullCursor(ctx: Context): Long =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(K_PULL_CURSOR, 0L)

    fun setPullCursor(ctx: Context, value: Long) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(K_PULL_CURSOR, value).apply()
    }

    /**
     * Second half of the pull cursor: the id of the last row consumed. A timestamp
     * alone cannot resume inside a group of equal timestamps, so paging skipped
     * rows that a restore had stamped together.
     */
    fun pullCursorId(ctx: Context): String? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_PULL_CURSOR_ID, null)

    fun setPullCursorId(ctx: Context, value: String?) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(K_PULL_CURSOR_ID, value).apply()
    }

    fun lastSyncAt(ctx: Context): Long =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(K_LAST_SYNC, 0L)

    fun setLastSyncAt(ctx: Context, value: Long) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(K_LAST_SYNC, value).apply()
    }

    fun bootstrap(ctx: Context, baseUrl: String): BootstrapResult {
        val url = baseUrl.trim().trimEnd('/') + "/v1/bootstrap"
        val body = JSONObject().put("device_name", android.os.Build.MODEL ?: "android").toString()
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10000; readTimeout = 15000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() } ?: ""
        if (code !in 200..299) throw RuntimeException("HTTP $code: $text")
        val o = JSONObject(text)
        return BootstrapResult(
            apiKey = o.getString("api_key"),
            keyId = o.optString("api_key_id", ""),
            userId = o.optString("user_id", ""),
            deviceId = o.optString("device_id", ""),
            prefix = o.optString("prefix", ""),
        )
    }

    fun revoke(ctx: Context, baseUrl: String, apiKey: String, keyId: String): Boolean {
        if (keyId.isBlank()) return false
        val url = baseUrl.trim().trimEnd('/') + "/v1/api-keys/" + keyId
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "DELETE"
            connectTimeout = 10000; readTimeout = 15000
            setRequestProperty("Authorization", "Bearer $apiKey")
        }
        val code = conn.responseCode
        conn.disconnect()
        return code in 200..299
    }

    /**
     * Authenticated JSON POST used by the sync engine. Throws on anything that is not 2xx so
     * the caller can bail out quietly; the credential itself is never logged or echoed.
     */
    fun postJson(baseUrl: String, path: String, bearer: String, body: JSONObject, idemKey: String? = null): JSONObject {
        val url = baseUrl.trim().trimEnd('/') + path
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            // Stable idempotency key: a retried push must not be replayed as a second write.
            if (!idemKey.isNullOrBlank()) setRequestProperty("Idempotency-Key", idemKey)
            connectTimeout = 10000; readTimeout = 20000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer $bearer")
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() } ?: ""
            if (code !in 200..299) throw RuntimeException("HTTP $code")
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }
}
