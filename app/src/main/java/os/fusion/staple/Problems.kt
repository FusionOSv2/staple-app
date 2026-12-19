package os.fusion.staple

import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * What to tell Warwick when a call fails, in words he can act on. The server is only on the tailnet, so most
 * "can't connect" failures mean Tailscale is off on the phone. Server errors keep the server's own message.
 */
fun friendlyProblem(e: Throwable): String = when (e) {
    is UnknownHostException, is ConnectException, is NoRouteToHostException, is SocketTimeoutException ->
        "Can't reach Staple. Is Tailscale on?"
    is SSLException -> "Staple's address answered, but not securely. Check the address."
    is ApiException -> if (e.status >= 500) "Staple had a problem: ${e.message}" else e.message ?: "Staple said no (${e.status})"
    else -> e.message ?: e.javaClass.simpleName
}

/** Short, practical next steps to show beside a connection or server problem. */
fun friendlyProblemTips(message: String?): List<String> = when {
    message == null -> emptyList()
    message.contains("Tailscale", ignoreCase = true) || message.contains("Can't reach", ignoreCase = true) -> listOf(
        "Check that Tailscale is turned on and signed in.",
        "Check your phone has Wi-Fi or mobile data.",
        "Wait a moment, then try again.",
    )
    message.contains("not securely", ignoreCase = true) -> listOf(
        "Double-check the Staple address starts with https://.",
        "Make sure Tailscale is connected to the right tailnet.",
    )
    message.contains("Staple had a problem", ignoreCase = true) -> listOf(
        "Staple hit a temporary problem on the server.",
        "Wait a minute and try again.",
    )
    else -> listOf(
        "Check that Tailscale is turned on.",
        "Refresh to see the latest list from Staple.",
    )
}
