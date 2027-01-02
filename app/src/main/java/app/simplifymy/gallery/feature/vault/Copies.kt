package app.simplifymy.gallery.feature.vault

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.vault.CopyResult
import app.simplifymy.gallery.core.vault.VaultCopies
import app.simplifymy.gallery.core.vault.VaultLock
import app.simplifymy.gallery.core.vault.isStrongPassword
import app.simplifymy.gallery.ui.component.DialogButtons
import app.simplifymy.gallery.ui.component.DialogCard
import app.simplifymy.gallery.ui.theme.ControlRadius
import app.simplifymy.gallery.ui.theme.GalleryTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class CopiesViewModel @Inject constructor(private val copies: VaultCopies, private val lock: VaultLock) : ViewModel() {

    private val _progress = MutableStateFlow<Float?>(null)
    val progress: StateFlow<Float?> = _progress.asStateFlow()

    fun holdOpen() = lock.holdOpen()

    fun save(target: Uri, password: String, onDone: (CopyResult) -> Unit) = working(onDone) {
        copies.save(target, password) { _progress.value = it }
    }

    fun restore(source: Uri, password: String, onDone: (CopyResult) -> Unit) = working(onDone) {
        copies.restore(source, password) {}
    }

    private fun working(onDone: (CopyResult) -> Unit, block: suspend () -> CopyResult) = viewModelScope.launch {
        _progress.value = 0f
        val result = block()
        _progress.value = null
        onDone(result)
    }
}

@Composable
fun SaveCopy(onDone: () -> Unit, viewModel: CopiesViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    var password by remember { mutableStateOf<String?>(null) }
    var target by rememberSaveable { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri == null) onDone() else target = uri
    }
    val secret = password
    val chosen = target
    if (secret == null) {
        PasswordDialog(
            title = stringResource(R.string.copy_save),
            message = stringResource(R.string.copy_password_new),
            twice = true,
            onConfirm = {
                password = it
                if (chosen == null) {
                    viewModel.holdOpen()
                    picker.launch("Private ${LocalDate.now()}.sgcopy")
                }
            },
            onDismiss = onDone,
        )
    } else if (chosen != null) {
        LaunchedEffect(Unit) {
            viewModel.save(chosen, secret) { result ->
                val message = if (result == CopyResult.Saved) R.string.copy_saved else R.string.copy_save_failed
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                onDone()
            }
        }
        Working(stringResource(R.string.copy_saving), progress?.let { "${(it * 100).toInt()}%" }.orEmpty())
    }
}

@Composable
fun RestoreCopy(onDone: () -> Unit, viewModel: CopiesViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    var source by rememberSaveable { mutableStateOf<Uri?>(null) }
    var error by remember { mutableStateOf<Int?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) onDone() else source = uri
    }
    LaunchedEffect(Unit) {
        if (source == null) {
            viewModel.holdOpen()
            picker.launch(arrayOf("*/*"))
        }
    }
    val chosen = source ?: return
    if (progress != null) {
        Working(stringResource(R.string.copy_restoring), stringResource(R.string.copy_restoring_hint))
        return
    }
    PasswordDialog(
        title = stringResource(R.string.copy_restore),
        message = stringResource(error ?: R.string.copy_password),
        isError = error != null,
        twice = false,
        onConfirm = { password ->
            viewModel.restore(chosen, password) { result ->
                when (result) {
                    CopyResult.WrongPassword -> error = R.string.copy_wrong_password
                    is CopyResult.Restored -> {
                        val message = if (result.complete) context.resources.getQuantityString(R.plurals.copy_restored, result.added, result.added)
                        else context.getString(R.string.copy_restore_partly, result.added)
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                        onDone()
                    }
                    else -> {
                        Toast.makeText(context, R.string.copy_not_a_copy, Toast.LENGTH_LONG).show()
                        onDone()
                    }
                }
            }
        },
        onDismiss = onDone,
    )
}

@Composable
private fun Working(title: String, hint: String) {
    DialogCard(title, onDismiss = {}) {
        Text(hint, style = GalleryTheme.type.meta, color = GalleryTheme.colors.textMuted, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun PasswordDialog(
    title: String,
    message: String,
    twice: Boolean,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    isError: Boolean = false,
) {
    val colors = GalleryTheme.colors
    val focus = remember { FocusRequester() }
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val valid = if (twice) isStrongPassword(first) && first == second else first.isNotEmpty()
    val problem = when {
        !twice || first.isEmpty() -> null
        !isStrongPassword(first) -> R.string.copy_password_weak
        second.isNotEmpty() && first != second -> R.string.copy_password_mismatch
        else -> null
    }
    val submit = { if (valid) onConfirm(first) }
    DialogCard(title, onDismiss) {
        LaunchedEffect(Unit) { focus.requestFocus() }
        Text(
            message,
            style = GalleryTheme.type.body,
            color = if (isError) colors.accent else colors.textMuted,
            modifier = Modifier.padding(top = 10.dp),
        )
        PasswordField(stringResource(R.string.lock_password), first, { first = it }, if (twice) ImeAction.Next else ImeAction.Done, submit, Modifier.focusRequester(focus))
        if (twice) PasswordField(stringResource(R.string.copy_password_again), second, { second = it }, ImeAction.Done, submit)
        if (problem != null) {
            Text(stringResource(problem), style = GalleryTheme.type.meta, color = colors.accent, modifier = Modifier.padding(top = 8.dp))
        }
        DialogButtons(enabled = valid, onDismiss = onDismiss, onConfirm = submit, confirmLabel = stringResource(R.string.action_next))
    }
}

@Composable
private fun PasswordField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    action: ImeAction,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        textStyle = GalleryTheme.type.body.copy(color = colors.text),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = action),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        decorationBox = { field ->
            if (value.isEmpty()) Text(label, style = GalleryTheme.type.body, color = colors.textFaint)
            field()
        },
        modifier = Modifier
            .padding(top = 12.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(ControlRadius))
            .background(colors.surface)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .then(modifier)
            .semantics { contentDescription = label },
    )
}
