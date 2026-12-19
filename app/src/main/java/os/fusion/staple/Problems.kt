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
