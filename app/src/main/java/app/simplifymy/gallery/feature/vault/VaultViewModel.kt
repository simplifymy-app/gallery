package app.simplifymy.gallery.feature.vault

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.simplifymy.gallery.core.settings.GallerySettings
import app.simplifymy.gallery.core.settings.SettingsRepository
import app.simplifymy.gallery.core.vault.LockType
import app.simplifymy.gallery.core.vault.VaultCopies
import app.simplifymy.gallery.core.vault.VaultFolder
import app.simplifymy.gallery.core.vault.VaultLock
import app.simplifymy.gallery.core.vault.VaultStore
import app.simplifymy.gallery.core.vault.Verdict
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.crypto.Cipher
import javax.inject.Inject

@HiltViewModel
class VaultViewModel @Inject constructor(
    private val lock: VaultLock,
    private val store: VaultStore,
    private val copies: VaultCopies,
    settings: SettingsRepository,
) : ViewModel() {

    val config = lock.config
    val unlocked = lock.unlocked

    val folders: StateFlow<List<VaultFolder>> =
        store.folders.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val settings: StateFlow<GallerySettings> =
        settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GallerySettings())

    val conversion = store.conversion
    val knowsSecret: Boolean get() = lock.knowsSecret

    val uncopied: StateFlow<Int> = copies.uncopied.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun setLock(type: LockType, secret: String, biometric: Boolean, onDone: () -> Unit) = viewModelScope.launch {
        if (lock.set(type, secret)) lock.setBiometric(biometric)
        onDone()
    }

    fun verify(secret: String, onResult: (Verdict) -> Unit) = viewModelScope.launch { onResult(lock.verify(secret)) }

    fun pauseLeft(): Long = lock.pauseLeft()

    fun setEncrypts(on: Boolean, onDone: () -> Unit) = viewModelScope.launch {
        lock.setEncrypts(on)
        store.convert()
        onDone()
    }

    fun resumeConversion() = store.convert()

    fun ownerCipher(): Cipher? = lock.ownerCipher()

    fun recover(cipher: Cipher): Boolean = lock.recover(cipher)

    fun setBiometric(on: Boolean) = lock.setBiometric(on)

    fun unlock() = lock.unlock()

    fun lock() = lock.lock()
}
