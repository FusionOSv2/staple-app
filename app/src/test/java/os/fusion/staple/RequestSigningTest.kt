package os.fusion.staple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class RequestSigningTest {
    private val emptyHash = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

    @Test fun `a GET signs the method, path, time and the hash of an empty body`() {
        assertEquals("GET\n/api/phone/feed\n1766140000\n$emptyHash",
            RequestSigning.stringToSign("get", "/api/phone/feed", 1_766_140_000, ByteArray(0)))
    }

    @Test fun `a POST signs the lowercase hex sha256 of the exact body bytes`() {
        val body = """{"id":"a1","decision":"approve"}""".toByteArray(Charsets.UTF_8)
        val s = RequestSigning.stringToSign("POST", "/api/phone/decide", 1_766_140_000, body)
        assertEquals("POST\n/api/phone/decide\n1766140000\n" + RequestSigning.sha256Hex(body), s)
        assertTrue(RequestSigning.sha256Hex(body).matches(Regex("[0-9a-f]{64}")))
        assertFalse(s.endsWith("\n"))
    }

    @Test fun `the query string is part of the path`() {
        assertTrue(RequestSigning.stringToSign("GET", "/api/phone/feed?since=1", 1, ByteArray(0)).startsWith("GET\n/api/phone/feed?since=1\n1\n"))
    }

    @Test fun `sha256Hex matches known values`() {
        assertEquals(emptyHash, RequestSigning.sha256Hex(ByteArray(0)))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", RequestSigning.sha256Hex("abc".toByteArray()))
    }

    @Test fun `a signature verifies with the public key the phone sends, and fails for any other string`() {
        val signer = TestSigner()
        val signed = RequestSigning.stringToSign("GET", "/api/phone/feed", 1_766_140_000, ByteArray(0))
        val sig = Base64.getEncoder().encodeToString(signer.sign(signed.toByteArray()))
        assertTrue(verify(signer.publicKeyBase64, signed, sig))
        assertFalse(verify(signer.publicKeyBase64, signed.replace("1766140000", "1766140001"), sig))
        assertFalse(verify(TestSigner().publicKeyBase64, signed, sig))
    }

    @Test fun `the key fingerprint is the first 16 hex of the key's sha256, in fours`() {
        val signer = TestSigner()
        val full = RequestSigning.sha256Hex(Base64.getDecoder().decode(signer.publicKeyBase64))
        assertEquals(full.take(16).chunked(4).joinToString(" "), keyFingerprint(signer.publicKeyBase64))
    }
}
