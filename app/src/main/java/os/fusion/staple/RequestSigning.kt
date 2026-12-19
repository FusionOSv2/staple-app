package os.fusion.staple

import java.security.MessageDigest

/**
 * What the phone signs (#242, the phone contract shared with #241):
 *   METHOD \n PATH \n TIME \n sha256(body)
 * METHOD in capitals; PATH as sent, with its query string if any; TIME in unix seconds, the same as X-Staple-Time;
 * sha256(body) as lowercase hex of the exact body bytes (an empty body for GET and DELETE). No newline after the last line.
 */
object RequestSigning {
    const val HEADER_DEVICE = "X-Staple-Device"
    const val HEADER_TIME = "X-Staple-Time"
    const val HEADER_SIGNATURE = "X-Staple-Signature"

    fun sha256Hex(body: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(body).joinToString("") { "%02x".format(it) }

    fun stringToSign(method: String, path: String, time: Long, body: ByteArray): String =
        "${method.uppercase()}\n$path\n$time\n${sha256Hex(body)}"
}

/** Signs for this phone. The real one lives in Android Keystore ([KeystoreSigner]); tests use a software key. */
interface RequestSigner {
    /** Base64 (standard, padded) of the public key's X.509 SubjectPublicKeyInfo DER. */
    val publicKeyBase64: String

    /** DER-encoded ECDSA signature, SHA256withECDSA over [data]. */
    fun sign(data: ByteArray): ByteArray
}

/** A short fingerprint of the public key, so Warwick can match the phone with the pairing request on the board. */
fun keyFingerprint(publicKeyBase64: String): String =
    RequestSigning.sha256Hex(java.util.Base64.getDecoder().decode(publicKeyBase64)).take(16).chunked(4).joinToString(" ")
