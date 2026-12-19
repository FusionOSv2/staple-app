package os.fusion.staple

import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PublicKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

/** The same signing as the phone's Keystore key, with a software P-256 key, so tests run on the JVM. */
class TestSigner : RequestSigner {
    val keys: KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    override val publicKeyBase64: String = Base64.getEncoder().encodeToString(keys.public.encoded)
    override fun sign(data: ByteArray): ByteArray =
        Signature.getInstance("SHA256withECDSA").run { initSign(keys.private); update(data); sign() }
}

/** What the server does (#241): decode the base64 SPKI key, check the base64 DER signature over the string. */
fun verify(publicKeyBase64: String, signed: String, signatureBase64: String): Boolean {
    val key: PublicKey = java.security.KeyFactory.getInstance("EC")
        .generatePublic(java.security.spec.X509EncodedKeySpec(Base64.getDecoder().decode(publicKeyBase64)))
    return Signature.getInstance("SHA256withECDSA").run {
        initVerify(key); update(signed.toByteArray(Charsets.UTF_8)); verify(Base64.getDecoder().decode(signatureBase64))
    }
}
