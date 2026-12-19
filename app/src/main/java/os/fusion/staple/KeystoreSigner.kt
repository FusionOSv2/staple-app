package os.fusion.staple

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

/**
 * One of the phone's two keys: ECDSA P-256 in Android Keystore. The private key never leaves the phone's secure hardware.
 *  - [DEVICE]: signs every call (the feed). Usable without a fingerprint.
 *  - [DECIDE]: signs only decide calls, and only straight after a strong-biometric fingerprint: Keystore refuses to sign
 *    otherwise. Sent at pairing as `decideKey`; the server checks decide calls against it alone (#241/#242 contract).
 * Each is made on first use and kept until the app starts over or is uninstalled. A new fingerprint enrolled on the phone
 * invalidates the decide key (Keystore's default), so the phone has to pair again.
 */
class KeystoreSigner(private val alias: String, private val needsFingerprint: Boolean) : RequestSigner {
    private val keyStore: KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun entry(): KeyStore.PrivateKeyEntry {
        if (!keyStore.containsAlias(alias)) generate()
        return keyStore.getEntry(alias, null) as KeyStore.PrivateKeyEntry
    }

    private fun generate() {
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
        if (needsFingerprint) {
            spec.setUserAuthenticationRequired(true)
            // 0 seconds: every single signature needs its own fingerprint, and only a strong biometric counts.
            spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            spec.setInvalidatedByBiometricEnrollment(true)
        }
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, PROVIDER).apply { initialize(spec.build()) }.generateKeyPair()
    }

    override val publicKeyBase64: String
        get() = Base64.getEncoder().encodeToString(entry().certificate.publicKey.encoded)

    private val privateKey: PrivateKey get() = entry().privateKey

    /** For the device key only. The decide key can't sign this way: it needs [signatureForFingerprint]. */
    override fun sign(data: ByteArray): ByteArray =
        Signature.getInstance(ALGORITHM).run {
            initSign(privateKey)
            update(data)
            sign()
        }

    /** A signature ready to hand to BiometricPrompt as its CryptoObject. After the fingerprint it signs exactly once. */
    fun signatureForFingerprint(): Signature = Signature.getInstance(ALGORITHM).apply { initSign(privateKey) }

    /** Forget this key, so the next pairing makes a new one. */
    fun reset() {
        if (keyStore.containsAlias(alias)) keyStore.deleteEntry(alias)
    }

    companion object {
        private const val PROVIDER = "AndroidKeyStore"
        private const val ALGORITHM = "SHA256withECDSA"
        fun device() = KeystoreSigner("staple-device", needsFingerprint = false)
        fun decide() = KeystoreSigner("staple-decide", needsFingerprint = true)
    }
}
