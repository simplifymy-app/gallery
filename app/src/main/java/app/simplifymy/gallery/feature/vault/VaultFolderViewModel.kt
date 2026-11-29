package app.simplifymy.gallery.feature.vault

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.core.settings.GallerySettings
import app.simplifymy.gallery.core.settings.SettingsRepository
import app.simplifymy.gallery.core.vault.VaultStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class VaultFolderUiState(
    val items: List<Medium> = emptyList(),
    val selected: Set<Long> = emptySet(),
    val settings: GallerySettings = GallerySettings(),
    val loaded: Boolean = false,
) {
    val selecting: Boolean get() = selected.isNotEmpty()
}

@HiltViewModel
class VaultFolderViewModel @Inject constructor(
    private val store: VaultStore,
    settings: SettingsRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    val title: String = savedStateHandle["name"] ?: ""
    val startId: Long? = savedStateHandle["mediumId"]
    private val selected = MutableStateFlow(emptySet<Long>())

    val state: StateFlow<VaultFolderUiState> =
        combine(store.media(checkNotNull(savedStateHandle["folderId"])), selected, settings.settings) { items, picked, config ->
            VaultFolderUiState(items, picked.intersect(items.map(Medium::id).toSet()), config, loaded = true)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), VaultFolderUiState())

    fun toggle(id: Long) {
        selected.value = selected.value.let { if (id in it) it - id else it + id }
    }

    fun selectAll() {
        selected.value = state.value.items.map(Medium::id).toSet()
    }

    fun clearSelection() {
        selected.value = emptySet()
    }

    fun restore(ids: Set<Long>, onDone: (Boolean) -> Unit) = viewModelScope.launch {
        val restored = store.restore(ids.toList())
        clearSelection()
        onDone(restored == ids.size)
    }

    fun delete(ids: Set<Long>) = viewModelScope.launch {
        store.discard(ids.toList())
        clearSelection()
    }
}
