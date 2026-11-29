package app.simplifymy.gallery.core.vault

import android.content.Context
import android.util.Base64
import androidx.annotation.StringRes
import androidx.core.content.edit
import app.simplifymy.gallery.R
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject
import javax.inject.Singleton

enum class LockType(@StringRes val labelRes: Int, @StringRes val promptRes: Int) {
    Pin(R.string.lock_pin, R.string.lock_enter_pin),
    Password(R.string.lock_password, R.string.lock_enter_password),
    Pattern(R.string.lock_pattern, R.string.lock_draw_pattern),
    ;

    fun accepts(secret: String) = secret.length >= MIN_SECRET && (this != Pin || secret.all(Char::isDigit))
}

data class LockConfig(val type: LockType, val biometric: Boolean)

private const val MIN_SECRET = 4
private const val ITERATIONS = 120_000
private const val KEY_BITS = 256
private const val SALT_BYTES = 16

fun hashSecret(secret: String, salt: ByteArray): ByteArray =
    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        .generateSecret(PBEKeySpec(secret.toCharArray(), salt, ITERATIONS, KEY_BITS))
        .encoded

@Singleton
class VaultLock @Inject constructor(@ApplicationContext context: Context) {

    private val prefs = context.getSharedPreferences("vault_lock", Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(read())
    private val _unlocked = MutableStateFlow(false)

    val config: StateFlow<LockConfig?> = _config.asStateFlow()
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    suspend fun set(type: LockType, secret: String) {
        val salt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)
        val hash = withContext(Dispatchers.Default) { hashSecret(secret, salt) }
        prefs.edit {
            putString(KEY_TYPE, type.name)
            putString(KEY_SALT, salt.encoded())
            putString(KEY_HASH, hash.encoded())
        }
        _config.value = read()
        _unlocked.value = true
    }

    suspend fun verify(secret: String): Boolean {
        val salt = prefs.getString(KEY_SALT, null)?.decoded() ?: return false
        val hash = prefs.getString(KEY_HASH, null)?.decoded() ?: return false
        val matches = withContext(Dispatchers.Default) { MessageDigest.isEqual(hashSecret(secret, salt), hash) }
        if (matches) _unlocked.value = true
        return matches
    }

    fun setBiometric(on: Boolean) {
        prefs.edit { putBoolean(KEY_BIOMETRIC, on) }
        _config.value = read()
    }

    fun unlock() {
        _unlocked.value = true
    }

    fun lock() {
        _unlocked.value = false
    }

    private fun read(): LockConfig? {
        val type = LockType.entries.firstOrNull { it.name == prefs.getString(KEY_TYPE, null) } ?: return null
        return LockConfig(type, prefs.getBoolean(KEY_BIOMETRIC, false))
    }

    private fun ByteArray.encoded() = Base64.encodeToString(this, Base64.NO_WRAP)

    private fun String.decoded() = Base64.decode(this, Base64.NO_WRAP)

    private companion object {
        const val KEY_TYPE = "type"
        const val KEY_SALT = "salt"
        const val KEY_HASH = "hash"
        const val KEY_BIOMETRIC = "biometric"
    }
}
