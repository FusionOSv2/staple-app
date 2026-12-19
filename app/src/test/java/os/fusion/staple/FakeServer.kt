package os.fusion.staple

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import kotlin.concurrent.thread

/**
 * A tiny HTTP/1.1 server on the loopback for the API tests. Android's unit-test
 * classpath has no com.sun.net.httpserver, so this reads requests off a plain socket.
 * One request per connection ("Connection: close"); header names are matched case-insensitively.
 */
class FakeServer(private val handle: (Request) -> Pair<Int, String>) {
    /** Sent as a Location header on 3xx replies, so a client that follows redirects would really go there. */
    @Volatile var location: String? = null

    data class Request(val method: String, val path: String, val headers: Map<String, String>, val body: String) {
        fun header(name: String): String? = headers[name.lowercase()]
    }

    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val port: Int get() = socket.localPort

    init {
        thread(isDaemon = true, name = "fake-staple") {
            while (!socket.isClosed) {
                val conn = try { socket.accept() } catch (_: SocketException) { break }
                conn.use { c ->
                    val input = c.getInputStream()
                    val head = readHead(input) ?: return@use
                    val lines = head.split("\r\n")
                    val (method, path) = lines[0].split(" ").let { it[0] to it[1] }
                    val headers = lines.drop(1).filter { ':' in it }
                        .associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
                    val length = headers["content-length"]?.toInt() ?: 0
                    val body = ByteArray(length).also { var n = 0; while (n < length) { val r = input.read(it, n, length - n); if (r < 0) break; n += r } }
                    val (status, text) = handle(Request(method, path, headers, body.toString(Charsets.UTF_8)))
                    val bytes = text.toByteArray()
                    val out = c.getOutputStream()
                    out.write(("HTTP/1.1 $status X\r\nContent-Type: application/json\r\n" +
                        (location?.takeIf { status in 300..399 }?.let { "Location: $it\r\n" } ?: "") +
                        "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray())
                    out.write(bytes)
                    out.flush()
                }
            }
        }
    }

    fun stop() = socket.close()

    private fun readHead(input: InputStream): String? {
        val buf = ByteArrayOutputStream()
        var last4 = 0
        while (true) {
            val b = input.read()
            if (b < 0) return null
            buf.write(b)
            last4 = (last4 shl 8) or b
            if (last4 == 0x0D0A0D0A) return buf.toString(Charsets.ISO_8859_1.name()).removeSuffix("\r\n\r\n")
        }
    }
}
