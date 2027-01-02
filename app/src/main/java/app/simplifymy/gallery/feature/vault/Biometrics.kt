package app.simplifymy.gallery.feature.vault

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import app.simplifymy.gallery.R
import javax.crypto.Cipher

const val FINGERPRINT = BIOMETRIC_STRONG
const val PHONE_LOCK = BIOMETRIC_STRONG or DEVICE_CREDENTIAL

fun Context.canAuthenticate(authenticators: Int) =
    getSystemService(BiometricManager::class.java).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS

fun Context.authenticate(title: String, authenticators: Int, cipher: Cipher? = null, onSuccess: (Cipher?) -> Unit) {
    val builder = BiometricPrompt.Builder(this)
        .setTitle(title)
        .setAllowedAuthenticators(authenticators)
    if (authenticators and DEVICE_CREDENTIAL == 0) {
        builder.setNegativeButton(getString(R.string.action_cancel), mainExecutor) { _, _ -> }
    }
    val callback = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess(result.cryptoObject?.cipher)
    }
    val prompt = builder.build()
    if (cipher == null) prompt.authenticate(CancellationSignal(), mainExecutor, callback)
    else prompt.authenticate(BiometricPrompt.CryptoObject(cipher), CancellationSignal(), mainExecutor, callback)
}
