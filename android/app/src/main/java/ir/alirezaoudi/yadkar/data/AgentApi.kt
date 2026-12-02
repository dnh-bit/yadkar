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

    data class BootstrapResult(val apiKey: String, val keyId: String, val userId: String, val deviceId: String, val prefix: String)

    fun serverUrl(ctx: Context): String = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_URL, "") ?: ""
    fun setServerUrl(ctx: Context, url: String) { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(K_URL, url.trim().trimEnd('/')).apply() }
    fun apiKey(ctx: Context): String = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_KEY, "") ?: ""
    fun keyId(ctx: Context): String = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_KEY_ID, "") ?: ""
    fun prefix(ctx: Context): String = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_PREFIX, "") ?: ""
    fun isRegistered(ctx: Context): Boolean = apiKey(ctx).isNotBlank()

    fun saveKey(ctx: Context, r: BootstrapResult) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(K_KEY, r.apiKey)
            .putString(K_KEY_ID, r.keyId)
            .putString(K_USER, r.userId)
            .putString(K_DEVICE, r.deviceId)
            .putString(K_PREFIX, r.prefix)
            .apply()
    }

    fun clearKey(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(K_KEY).remove(K_KEY_ID).remove(K_PREFIX).apply()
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
        return code in 200..299
    }
}
