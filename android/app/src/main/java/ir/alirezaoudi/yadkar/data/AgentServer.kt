package ir.alirezaoudi.yadkar.data

import java.net.URI

/** A saved endpoint is not a label. Reading preferences never writes or redirects a legacy URL. */
internal class AgentServer private constructor(val url: String) {
    val isDefault get() = url == DEFAULT
    val editorText get() = if (isDefault) "" else url
    fun reset() = AgentServer(DEFAULT)

    companion object {
        private const val DEFAULT = "https://yadkar.alirezaoudi.ir"

        fun stored(raw: String?): AgentServer {
            val value = raw.orEmpty().trim().trimEnd('/')
            return if (value.isEmpty() || value.equals(DEFAULT, true) || value.equals("$DEFAULT:443", true)) {
                AgentServer(DEFAULT)
            } else AgentServer(value)
        }

        /** The client appends /v1/... to this base. Queries and fragments cannot be bases. */
        fun custom(raw: String): AgentServer? {
            val value = raw.trim().trimEnd('/')
            val uri = runCatching { URI(value) }.getOrNull() ?: return null
            if (!uri.scheme.equals("https", true) && !uri.scheme.equals("http", true)) return null
            if (uri.host.isNullOrBlank() || uri.rawAuthority.endsWith(':') || uri.rawUserInfo != null ||
                uri.rawQuery != null || uri.rawFragment != null || (uri.port != -1 && uri.port !in 1..65535)) return null
            return stored(value)
        }
    }
}
