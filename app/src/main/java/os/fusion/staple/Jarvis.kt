package os.fusion.staple

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.SSLException

/** staple#404: the two ways into JARVIS. The link says which door only: it never carries words, and sends nothing by itself. */
enum class JarvisDoor(val query: String) { Talk("open=talk"), NewChat("open=new") }

/** What he typed, made into JARVIS's address: https only, and the site alone (any path, question or name in it is dropped or refused). */
fun jarvisAddress(raw: String): String? {
    val url = URL(normaliseServerUrl(raw) ?: return null)
    if (url.userInfo != null || url.host.any { it.isWhitespace() }) return null
    return "https://" + url.host + if (url.port == -1) "" else ":${url.port}"
}

fun jarvisLink(address: String, door: JarvisDoor): String = "$address/?${door.query}"

/** JARVIS's address, on this phone only. Kept apart from the pairing, so "Start over" doesn't lose it. */
class JarvisStore(context: Context) {
    private val p = context.getSharedPreferences("jarvis", Context.MODE_PRIVATE)
    var address: String?
        get() = p.getString("address", null)
        set(v) { p.edit().putString("address", v).apply() }
}

/**
 * Asks once whether anything answers at JARVIS's address: null when it does (a sign-in page counts), or what to tell Warwick.
 * Only ever called when he taps a button. It sends no key, name or words, and follows no redirect.
 */
fun jarvisProblem(address: String, timeoutMs: Int = 6000): String? = try {
    val c = URL("$address/").openConnection() as HttpURLConnection
    try {
        c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
        c.instanceFollowRedirects = false; c.useCaches = false
        if (c.responseCode >= 500) "JARVIS isn't answering. It may be off or restarting." else null
    } finally { c.disconnect() }
} catch (e: SSLException) {
    "JARVIS's address answered, but not securely. Check the address."
} catch (e: java.io.IOException) {
    "Can't reach JARVIS. Is Tailscale on?"
}
