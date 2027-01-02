package app.simplifymy.gallery.core.vault

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import androidx.annotation.StringRes
import androidx.core.content.edit
import app.simplifymy.gallery.R
import com.google.crypto.tink.subtle.AesGcmJce
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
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

data class LockConfig(val type: LockType, val biometric: Boolean, val sealed: Boolean = false, val encrypts: Boolean? = null)

enum class Verdict { Right, Wrong, KeyLost, TooSoon }

private const val MIN_SECRET = 4
private const val ITERATIONS = 120_000
private const val KEY_BITS = 256
private const val SALT_BYTES = 16

fun hashSecret(secret: String, salt: ByteArray): ByteArray =
    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        .generateSecret(PBEKeySpec(secret.toCharArray(), salt, ITERATIONS, KEY_BITS))
        .encoded

private const val HOLD_MS = 180_000L
private const val FREE_TRIES = 5
private const val FIRST_PAUSE_MS = 30_000L
private const val LONGEST_PAUSE_MS = 3_600_000L

fun pauseAfter(failures: Int): Long =
    if (failures < FREE_TRIES) 0L
    else (FIRST_PAUSE_MS shl (failures - FREE_TRIES).coerceAtMost(10)).coerceAtMost(LONGEST_PAUSE_MS)

fun pauseLeft(failures: Int, failedAt: Long, now: Long): Long =
    (pauseAfter(failures) - (now - failedAt)).coerceIn(0L, pauseAfter(failures))

@Singleton
class VaultLock @Inject constructor(@ApplicationContext private val context: Context) {

    private val prefs = context.getSharedPreferences("vault_lock", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _config = MutableStateFlow(read())
    private val _unlocked = MutableStateFlow(false)
    private val _cipher = MutableStateFlow<VaultCipher?>(null)
    private var master: ByteArray? = null
    private var secret: String? = null
    private val keys = Mutex()
    private var held = false
    private var closing: Job? = null

    val config: StateFlow<LockConfig?> = _config.asStateFlow()
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    val cipher: StateFlow<VaultCipher?> = _cipher.asStateFlow()

    val knowsSecret: Boolean get() = secret != null

    suspend fun set(type: LockType, secret: String): Boolean = keys.withLock {
        val key = master
        if (_config.value?.sealed == true && key == null) return@withLock false
        if (key != null) wrap(key, secret, type) else storeHash(type, secret)
        opened(key, secret)
        true
    }

    suspend fun verify(secret: String): Verdict = keys.withLock {
        if (pauseLeft() > 0) return@withLock Verdict.TooSoon
        val failures = prefs.getInt(KEY_FAILURES, 0)
        recordFailures(failures + 1)
        val verdict = if (_config.value?.sealed == true) unwrap(secret) else compare(secret)
        if (verdict == Verdict.KeyLost) recordFailures(failures)
        verdict
    }

    fun pauseLeft(): Long {
        val sameBoot = prefs.getInt(KEY_FAILED_BOOT, 0) == bootCount()
        val failedAt = if (sameBoot) prefs.getLong(KEY_FAILED_AT, 0L) else 0L
        return pauseLeft(prefs.getInt(KEY_FAILURES, 0), failedAt, SystemClock.elapsedRealtime())
    }

    private fun bootCount() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    private fun recordFailures(count: Int) = prefs.edit(commit = true) {
        putInt(KEY_FAILURES, count)
        putLong(KEY_FAILED_AT, SystemClock.elapsedRealtime())
        putInt(KEY_FAILED_BOOT, bootCount())
    }

    private fun forgetFailures() = prefs.edit {
        remove(KEY_FAILURES)
        remove(KEY_FAILED_AT)
        remove(KEY_FAILED_BOOT)
    }

    private suspend fun compare(secret: String): Verdict {
        val salt = prefs.getString(KEY_SALT, null)?.decoded() ?: return Verdict.Wrong
        val hash = prefs.getString(KEY_HASH, null)?.decoded() ?: return Verdict.Wrong
        val matches = withContext(Dispatchers.Default) { MessageDigest.isEqual(hashSecret(secret, salt), hash) }
        if (!matches) return Verdict.Wrong
        opened(null, secret)
        return Verdict.Right
    }

    suspend fun setEncrypts(on: Boolean) = keys.withLock {
        val type = checkNotNull(_config.value).type
        if (on && master == null) {
            val key = ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes)
            wrap(key, checkNotNull(secret), type)
            opened(key, secret)
        }
        prefs.edit(commit = true) { putBoolean(KEY_ENCRYPTS, on) }
        _config.value = read()
    }

    suspend fun dropKey() = keys.withLock {
        val known = secret ?: return@withLock
        storeHash(checkNotNull(_config.value).type, known)
        master = null
        _cipher.value = null
        runCatching { PhoneKeys.clear() }
    }

    fun setBiometric(on: Boolean) {
        prefs.edit { putBoolean(KEY_BIOMETRIC, on) }
        _config.value = read()
    }

    fun ownerCipher(): Cipher? = prefs.getString(KEY_OWNER, null)?.let { PhoneKeys.ownerCipher() }

    fun recover(cipher: Cipher): Boolean {
        val key = runCatching { cipher.doFinal(prefs.getString(KEY_OWNER, null)?.decoded()) }.getOrNull() ?: return false
        master = key
        _cipher.value = VaultCipher(key)
        return true
    }

    fun unlock() {
        if (_config.value?.sealed == true && master == null) return
        forgetFailures()
        _unlocked.value = true
    }

    fun lock() {
        _unlocked.value = false
        _cipher.value = null
        master = null
        secret = null
        held = false
    }

    fun holdOpen() {
        held = true
    }

    fun onHidden() {
        if (!held) return lock()
        closing = scope.launch {
            delay(HOLD_MS)
            lock()
        }
    }

    fun onShown() {
        closing?.cancel()
        closing = null
        held = false
    }

    private suspend fun storeHash(type: LockType, secret: String) {
        val salt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)
        val hash = withContext(Dispatchers.Default) { hashSecret(secret, salt) }
        prefs.edit(commit = true) {
            putString(KEY_TYPE, type.name)
            putString(KEY_SALT, salt.encoded())
            putString(KEY_HASH, hash.encoded())
            remove(KEY_WRAPPED)
            remove(KEY_OWNER)
        }
        _config.value = read()
    }

    private suspend fun wrap(key: ByteArray, secret: String, type: LockType) {
        val salt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)
        val (wrapped, owner) = withContext(Dispatchers.Default) {
            val sealed = PhoneKeys.seal(AesGcmJce(hashSecret(secret, salt)).encrypt(key, salt))
            check(AesGcmJce(hashSecret(secret, salt)).decrypt(PhoneKeys.open(sealed), salt).contentEquals(key))
            sealed to PhoneKeys.sealForOwner(key)
        }
        val saved = prefs.edit()
            .putString(KEY_TYPE, type.name)
            .putString(KEY_SALT, salt.encoded())
            .putString(KEY_WRAPPED, wrapped.encoded())
            .putString(KEY_OWNER, owner?.encoded())
            .remove(KEY_HASH)
            .commit()
        check(saved) { "Unable to save the key." }
        _config.value = read()
    }

    private suspend fun unwrap(secret: String): Verdict = withContext(Dispatchers.Default) {
        val salt = prefs.getString(KEY_SALT, null)?.decoded() ?: return@withContext Verdict.KeyLost
        val wrapped = prefs.getString(KEY_WRAPPED, null)?.decoded() ?: return@withContext Verdict.KeyLost
        val inner = runCatching { PhoneKeys.open(wrapped) }.getOrNull() ?: return@withContext Verdict.KeyLost
        val key = runCatching { AesGcmJce(hashSecret(secret, salt)).decrypt(inner, salt) }.getOrNull()
            ?: return@withContext Verdict.Wrong
        if (ownerCipher() == null) PhoneKeys.sealForOwner(key)?.let { prefs.edit { putString(KEY_OWNER, it.encoded()) } }
        opened(key, secret)
        Verdict.Right
    }

    private fun opened(key: ByteArray?, known: String?) {
        master = key
        secret = known
        _cipher.value = key?.let(::VaultCipher)
        forgetFailures()
        _unlocked.value = true
    }

    private fun read(): LockConfig? {
        val type = LockType.entries.firstOrNull { it.name == prefs.getString(KEY_TYPE, null) } ?: return null
        return LockConfig(
            type = type,
            biometric = prefs.getBoolean(KEY_BIOMETRIC, false),
            sealed = prefs.contains(KEY_WRAPPED),
            encrypts = if (prefs.contains(KEY_ENCRYPTS)) prefs.getBoolean(KEY_ENCRYPTS, false) else null,
        )
    }

    private fun ByteArray.encoded() = Base64.encodeToString(this, Base64.NO_WRAP)

    private fun String.decoded() = Base64.decode(this, Base64.NO_WRAP)

    private companion object {
        const val KEY_TYPE = "type"
        const val KEY_SALT = "salt"
        const val KEY_HASH = "hash"
        const val KEY_BIOMETRIC = "biometric"
        const val KEY_WRAPPED = "wrapped"
        const val KEY_OWNER = "owner"
        const val KEY_ENCRYPTS = "encrypts"
        const val KEY_FAILURES = "failures"
        const val KEY_FAILED_AT = "failed_at"
        const val KEY_FAILED_BOOT = "failed_boot"
    }
}
