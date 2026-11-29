package app.simplifymy.gallery.feature.vault

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.simplifymy.gallery.core.settings.GallerySettings
import app.simplifymy.gallery.core.settings.SettingsRepository
import app.simplifymy.gallery.core.vault.LockType
import app.simplifymy.gallery.core.vault.VaultFolder
import app.simplifymy.gallery.core.vault.VaultLock
import app.simplifymy.gallery.core.vault.VaultStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class VaultViewModel @Inject constructor(
    private val lock: VaultLock,
    store: VaultStore,
    settings: SettingsRepository,
) : ViewModel() {

    val config = lock.config
    val unlocked = lock.unlocked

    val folders: StateFlow<List<VaultFolder>> =
        store.folders.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val settings: StateFlow<GallerySettings> =
        settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GallerySettings())

    fun setLock(type: LockType, secret: String, biometric: Boolean, onDone: () -> Unit) = viewModelScope.launch {
        lock.set(type, secret)
        lock.setBiometric(biometric)
        onDone()
    }

    fun verify(secret: String, onResult: (Boolean) -> Unit) = viewModelScope.launch { onResult(lock.verify(secret)) }

    fun setBiometric(on: Boolean) = lock.setBiometric(on)

    fun unlock() = lock.unlock()

    fun lock() = lock.lock()
}
