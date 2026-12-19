package os.fusion.staple

import android.content.Context

/** What the app remembers: the server's address and this phone's device id. Never a key: that stays in Keystore. */
class Prefs(context: Context) {
    private val p = context.getSharedPreferences("staple", Context.MODE_PRIVATE)

    var serverUrl: String?
        get() = p.getString("serverUrl", null)
        set(v) { p.edit().putString("serverUrl", v).apply() }

    var deviceId: String?
        get() = p.getString("deviceId", null)
        set(v) { p.edit().putString("deviceId", v).apply() }

    /** True once the board has approved this phone, so a cold start without cache shows Loading instead of Waiting. */
    var approved: Boolean
        get() = p.getBoolean("approved", false)
        set(v) { p.edit().putBoolean("approved", v).apply() }

    fun clear() { p.edit().clear().apply() }
}

/**
 * What he typed, made into a server address: spaces trimmed, and https:// added when there's no scheme
 * (the long tailnet name is the part worth typing). Still https only: an http:// address is refused.
 */
fun normaliseServerUrl(raw: String): String? {
    val t = raw.trim()
    if (t.isEmpty()) return null
    return checkServerUrl(if ("://" in t) t else "https://$t")
}

/** The server address must be https: the phone's signatures and Warwick's decisions never go in the clear. */
fun checkServerUrl(raw: String): String? {
    val url = raw.trim().trimEnd('/')
    val parsed = runCatching { java.net.URL(url) }.getOrNull() ?: return null
    if (parsed.protocol != "https" || parsed.host.isNullOrBlank()) return null
    return url
}

/** An item's link, only if it is a web address (http or https); anything else (intent:, file:, javascript:) is not opened. */
fun openableLink(raw: String?): String? {
    val uri = runCatching { java.net.URI(raw?.trim() ?: return null) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase() ?: return null
    if (scheme != "https" && scheme != "http") return null
    if (uri.host.isNullOrBlank()) return null
    return uri.toString()
}
