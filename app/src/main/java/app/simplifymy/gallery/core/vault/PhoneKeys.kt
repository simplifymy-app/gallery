package app.simplifymy.gallery.core.vault

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource

private const val STORE = "AndroidKeyStore"
private const val PHONE_KEY = "vault_phone"
private const val OWNER_KEY = "vault_owner"
private const val GCM = "AES/GCM/NoPadding"
private const val OAEP = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding"
private const val IV_BYTES = 12
private const val TAG_BITS = 128
private val PADDING = OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT)

internal object PhoneKeys {

    private val store: KeyStore get() = KeyStore.getInstance(STORE).apply { load(null) }

    fun seal(data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(GCM)
        cipher.init(Cipher.ENCRYPT_MODE, phoneKey() ?: createPhoneKey())
        return cipher.iv + cipher.doFinal(data)
    }

    fun open(sealed: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(GCM)
        cipher.init(Cipher.DECRYPT_MODE, checkNotNull(phoneKey()), GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
        return cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
    }

    fun sealForOwner(data: ByteArray): ByteArray? = runCatching {
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, STORE)
        generator.initialize(
            KeyGenParameterSpec.Builder(OWNER_KEY, KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(2048)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
                .build()
        )
        val public = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(generator.generateKeyPair().public.encoded))
        Cipher.getInstance(OAEP).run {
            init(Cipher.ENCRYPT_MODE, public, PADDING)
            doFinal(data)
        }
    }.getOrNull()

    fun ownerCipher(): Cipher? = runCatching {
        Cipher.getInstance(OAEP).apply { init(Cipher.DECRYPT_MODE, checkNotNull(store.getKey(OWNER_KEY, null)), PADDING) }
    }.getOrNull()

    fun clear() {
        store.run {
            deleteEntry(PHONE_KEY)
            deleteEntry(OWNER_KEY)
        }
    }

    private fun phoneKey() = store.getKey(PHONE_KEY, null) as SecretKey?

    private fun createPhoneKey(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).run {
        init(
            KeyGenParameterSpec.Builder(PHONE_KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        generateKey()
    }
}
