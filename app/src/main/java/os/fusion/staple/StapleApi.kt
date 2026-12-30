package os.fusion.staple

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/** The server answered, but not with success. */
open class ApiException(val status: Int, message: String) : IOException(message)

/** 401 or 403 on a signed call: the phone isn't approved yet, or has been revoked. */
class NotApprovedException(status: Int) : ApiException(status, "This phone isn't approved on the board yet")

data class PairResult(val deviceId: String, val status: String)

/**
 * The Staple server's phone API (#241). Every call but pair is signed: the feed by the device key ([signer]), a decide call
 * only by the decide key, whose signature is made after a fingerprint and passed in as `signDecide`.
 * Blocking: call it off the main thread.
 */
class StapleApi(
    baseUrl: String,
    private val signer: RequestSigner,
    private val now: () -> Long = { System.currentTimeMillis() / 1000 },
    private val timeoutMs: Int = 15_000,
) {
    private val base = baseUrl.trim().trimEnd('/')

    fun pair(deviceName: String, decideKeyBase64: String): PairResult {
        val body = JSONObject().put("deviceName", deviceName).put("publicKey", signer.publicKeyBase64).put("decideKey", decideKeyBase64).toString()
        val o = JSONObject(call("POST", "/api/phone/pair", body, deviceId = null))
        return PairResult(o.getString("deviceId"), o.optString("status", "pending"))
    }

    fun feed(deviceId: String): Feed = FeedParser.parse(call("GET", "/api/phone/feed", null, deviceId))

    /** [signDecide] signs with the decide key: after the fingerprint, the CryptoObject's signature; in tests, a software key. */
    fun decide(deviceId: String, id: String, approve: Boolean, note: String? = null, wording: String? = null, signDecide: (ByteArray) -> ByteArray) {
        val body = JSONObject().put("id", id).put("decision", if (approve) "approve" else "reject")
        if (!note.isNullOrBlank()) body.put("note", note)
        // Only a board that sent the wording knows what it is.
        if (wording != null) body.put("wording", wording)
        val o = JSONObject(call("POST", "/api/phone/decide", body.toString(), deviceId, signDecide))
        if (!o.optBoolean("ok", false)) throw ApiException(200, o.optString("error", "The server didn't accept the decision"))
    }

    /** staple#504: signed like a decision, but never a yes or a no. No [reason] is sent as none, not as an empty one. */
    fun passBack(deviceId: String, item: PassBack, reason: String?, signDecide: (ByteArray) -> ByteArray) {
        val body = JSONObject().put("kind", item.kind).put("id", item.id).put("wording", item.wording)
        if (!reason.isNullOrBlank()) body.put("reason", reason)
        val o = JSONObject(call("POST", "/api/phone/pass-back", body.toString(), deviceId, signDecide))
        if (!o.optBoolean("ok", false)) throw ApiException(200, o.optString("error", "The server didn't accept it"))
    }

    /** staple#409: signed like a decision. The wording shows the server exactly what he was looking at when he answered. */
    fun answer(deviceId: String, question: Question, answer: Answer, signDecide: (ByteArray) -> ByteArray) {
        val body = JSONObject().put("id", question.id).put("wording", question.wording)
        when (answer) {
            is Answer.Pick -> body.put("choice", answer.choice.id)
            is Answer.Words -> body.put("words", answer.text)
        }
        val o = JSONObject(call("POST", "/api/phone/answer", body.toString(), deviceId, signDecide))
        if (!o.optBoolean("ok", false)) throw ApiException(200, o.optString("error", "The server didn't accept the answer"))
    }

    private fun call(method: String, path: String, body: String?, deviceId: String?, sign: (ByteArray) -> ByteArray = signer::sign): String {
        val url = URL(base + path)
        val bytes = body?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.instanceFollowRedirects = false   // a redirect would send the signature somewhere unsigned for
            conn.setRequestProperty("Accept", "application/json")
            if (deviceId != null) {
                val time = now()
                // PATH is the path as sent, with any query string; URL.file is exactly that.
                val signed = RequestSigning.stringToSign(method, url.file, time, bytes)
                conn.setRequestProperty(RequestSigning.HEADER_DEVICE, deviceId)
                conn.setRequestProperty(RequestSigning.HEADER_TIME, time.toString())
                conn.setRequestProperty(RequestSigning.HEADER_SIGNATURE, Base64.getEncoder().encodeToString(sign(signed.toByteArray(Charsets.UTF_8))))
            }
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use { it.write(bytes) }
            }
            // A 401 to a streamed POST makes HttpURLConnection throw instead of returning the status.
            val status = try { conn.responseCode } catch (e: java.net.HttpRetryException) {
                if (deviceId != null && (e.responseCode() == 401 || e.responseCode() == 403)) throw NotApprovedException(e.responseCode())
                throw ApiException(e.responseCode(), "The server answered ${e.responseCode()}")
            }
            val text = (if (status in 200..299) conn.inputStream else conn.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            if (status in 200..299) return text
            if (deviceId != null && (status == 401 || status == 403)) throw NotApprovedException(status)
            throw ApiException(status, errorText(status, text))
        } finally {
            conn.disconnect()
        }
    }

    private fun errorText(status: Int, text: String): String =
        runCatching { JSONObject(text).optString("error") }.getOrNull()?.takeIf { it.isNotBlank() } ?: "The server answered $status"
}
