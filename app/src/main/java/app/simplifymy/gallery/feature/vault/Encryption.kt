package app.simplifymy.gallery.feature.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.vault.Conversion
import app.simplifymy.gallery.ui.component.ConfirmDialog
import app.simplifymy.gallery.ui.component.DialogButton
import app.simplifymy.gallery.ui.component.DialogCard
import app.simplifymy.gallery.ui.theme.ControlRadius
import app.simplifymy.gallery.ui.theme.GalleryTheme
import app.simplifymy.gallery.ui.theme.Spacing

@Composable
internal fun EncryptionSwitch(
    on: Boolean,
    onDone: () -> Unit,
    onCancel: () -> Unit,
    viewModel: VaultViewModel,
    screen: @Composable (@Composable () -> Unit) -> Unit = { VaultScreenDialog(onCancel, it) },
) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    var confirming by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val choose = { encrypts: Boolean ->
        if (!busy) {
            busy = true
            viewModel.setEncrypts(encrypts, onDone)
        }
    }
    val apply = { choose(on) }
    val proceed = { if (viewModel.knowsSecret) apply() else confirming = true }
    val current = config ?: return
    when {
        confirming -> screen { ConfirmSecret(current, viewModel, onDone = { apply() }, onCancel = onCancel) }
        on -> EncryptQuestion(onEncrypt = { proceed() }, onPlain = { choose(false) }, onDismiss = onCancel, enabled = !busy)
        else -> ConfirmDialog(
            title = stringResource(R.string.encrypt_off_title),
            message = stringResource(R.string.encrypt_off_message),
            confirmLabel = stringResource(R.string.encrypt_off_action),
            onConfirm = { proceed() },
            onDismiss = onCancel,
        )
    }
}

@Composable
private fun EncryptQuestion(onEncrypt: () -> Unit, onPlain: () -> Unit, onDismiss: () -> Unit, enabled: Boolean) {
    val context = LocalContext.current
    val colors = GalleryTheme.colors
    val phoneLocked = remember { context.canAuthenticate(PHONE_LOCK) }
    DialogCard(stringResource(R.string.encrypt_title), onDismiss) {
        Text(
            stringResource(R.string.encrypt_message),
            style = GalleryTheme.type.body,
            color = colors.text,
            modifier = Modifier.padding(top = 10.dp),
        )
        listOf(
            if (phoneLocked) R.string.encrypt_forgot else R.string.encrypt_forgot_no_lock,
            R.string.encrypt_uninstall,
            R.string.encrypt_later,
        ).forEach {
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("•", style = GalleryTheme.type.body, color = colors.accent)
                Text(stringResource(it), style = GalleryTheme.type.body, color = colors.textMuted)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(Spacing.base, Alignment.End),
        ) {
            DialogButton(stringResource(R.string.encrypt_no), filled = false, enabled = enabled, onClick = onPlain)
            DialogButton(stringResource(R.string.encrypt_yes), filled = true, enabled = enabled, onClick = onEncrypt)
        }
    }
}

@Composable
internal fun ConversionNote(conversion: Conversion, onRetry: () -> Unit) {
    if (conversion.failed) {
        VaultNote(stringResource(R.string.encrypt_failed), stringResource(R.string.encrypt_retry), onRetry)
        return
    }
    val text = if (conversion.encrypting) R.string.encrypt_progress else R.string.decrypt_progress
    VaultNote(stringResource(text, conversion.done + 1, conversion.total))
}

@Composable
internal fun VaultNote(text: String, action: String? = null, onClick: () -> Unit = {}) {
    val colors = GalleryTheme.colors
    Row(
        modifier = Modifier
            .padding(horizontal = Spacing.screen)
            .padding(bottom = 14.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(ControlRadius))
            .background(colors.surface)
            .clickable(enabled = action != null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = GalleryTheme.type.meta, color = colors.text, modifier = Modifier.weight(1f))
        if (action != null) Text(action, style = GalleryTheme.type.label, color = colors.accent)
    }
}
