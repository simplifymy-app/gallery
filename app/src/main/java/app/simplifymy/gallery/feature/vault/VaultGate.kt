package app.simplifymy.gallery.feature.vault

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.vault.LockConfig
import app.simplifymy.gallery.core.vault.LockType
import app.simplifymy.gallery.ui.component.DialogButton
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.BackAction
import app.simplifymy.gallery.ui.component.IconAction
import app.simplifymy.gallery.ui.component.SegmentedPicker
import app.simplifymy.gallery.ui.component.ToggleRow
import app.simplifymy.gallery.ui.component.iconSize
import app.simplifymy.gallery.ui.theme.ControlRadius
import app.simplifymy.gallery.ui.theme.GalleryTheme
import app.simplifymy.gallery.ui.theme.Spacing

@Composable
fun VaultGate(onCancel: () -> Unit, viewModel: VaultViewModel = hiltViewModel(), content: @Composable () -> Unit) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val unlocked by viewModel.unlocked.collectAsStateWithLifecycle()
    var resetting by rememberSaveable { mutableStateOf(false) }
    SecureWindow()
    val current = config
    when {
        current == null || resetting -> LockSetup(
            onCancel = { if (resetting) resetting = false else onCancel() },
            onDone = { type, secret, biometric -> viewModel.setLock(type, secret, biometric) { resetting = false } },
        )
        !unlocked -> UnlockScreen(
            config = current,
            onVerify = viewModel::verify,
            onBiometric = viewModel::unlock,
            onForgot = { resetting = true },
            onCancel = onCancel,
        )
        else -> content()
    }
}

@Composable
fun LockSetup(onCancel: () -> Unit, onDone: (LockType, String, Boolean) -> Unit) {
    val context = LocalContext.current
    val fingerprint = remember { context.canAuthenticate(FINGERPRINT) }
    var type by rememberSaveable { mutableStateOf(LockType.Pin) }
    var first by rememberSaveable { mutableStateOf<String?>(null) }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    var biometric by rememberSaveable { mutableStateOf(fingerprint) }
    BackHandler(onBack = onCancel)

    LockLayout(
        title = stringResource(if (first == null) R.string.lock_choose else R.string.lock_confirm),
        message = error?.let { stringResource(it) } ?: stringResource(type.promptRes),
        isError = error != null,
        onBack = onCancel,
    ) {
        if (first == null) {
            SegmentedPicker(LockType.entries, type, { type = it; error = null }) { stringResource(it.labelRes) }
        }
        SecretInput(type, key = first, submitLabel = stringResource(if (first == null) R.string.action_next else R.string.action_save)) { secret ->
            val chosen = first
            when {
                chosen == null && !type.accepts(secret) -> error = R.string.lock_too_short
                chosen == null -> { first = secret; error = null }
                chosen == secret -> onDone(type, secret, biometric && fingerprint)
                else -> { first = null; error = R.string.lock_mismatch }
            }
        }
        if (fingerprint && first == null) {
            ToggleRow(stringResource(R.string.lock_fingerprint), stringResource(R.string.lock_fingerprint_hint), biometric) { biometric = it }
        }
    }
}

@Composable
private fun UnlockScreen(
    config: LockConfig,
    onVerify: (String, (Boolean) -> Unit) -> Unit,
    onBiometric: () -> Unit,
    onForgot: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val title = stringResource(R.string.vault_title)
    val fingerprint = remember { config.biometric && context.canAuthenticate(FINGERPRINT) }
    val recoverable = remember { context.canAuthenticate(PHONE_LOCK) }
    var wrong by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val promptFingerprint = { context.authenticate(title, FINGERPRINT, onBiometric) }
    BackHandler(onBack = onCancel)
    LaunchedEffect(Unit) { if (fingerprint) promptFingerprint() }

    LockLayout(
        title = title,
        message = stringResource(if (wrong) R.string.lock_wrong else config.type.promptRes),
        isError = wrong,
        onBack = onCancel,
    ) {
        SecretInput(config.type, key = attempt, submitLabel = stringResource(R.string.action_unlock)) { secret ->
            onVerify(secret) { ok ->
                wrong = !ok
                attempt++
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.screen)) {
            if (fingerprint) LinkText(stringResource(R.string.lock_use_fingerprint), promptFingerprint)
            if (recoverable) {
                LinkText(stringResource(R.string.lock_forgot)) {
                    context.authenticate(context.getString(R.string.lock_reset_title), PHONE_LOCK, onForgot)
                }
            }
        }
    }
}

@Composable
private fun LockLayout(
    title: String,
    message: String,
    isError: Boolean,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = GalleryTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp)) {
            BackAction(onClick = onBack)
        }
        Spacer(Modifier.height(40.dp))
        Icon(GalleryIcons.Lock, contentDescription = null, tint = colors.accent, modifier = Modifier.iconSize(32.dp))
        Spacer(Modifier.height(18.dp))
        Text(title, style = GalleryTheme.type.title, color = colors.text, textAlign = TextAlign.Center)
        Text(
            message,
            style = GalleryTheme.type.meta,
            color = if (isError) colors.accent else colors.textMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp, bottom = 24.dp, start = Spacing.screen, end = Spacing.screen),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
            content = content,
        )
    }
}

@Composable
private fun SecretInput(type: LockType, key: Any?, submitLabel: String, onSubmit: (String) -> Unit) {
    if (type == LockType.Pattern) {
        PatternPad(onComplete = onSubmit)
        return
    }
    val colors = GalleryTheme.colors
    val focus = remember { FocusRequester() }
    var value by remember(type, key) { mutableStateOf("") }
    val submit = { if (value.isNotEmpty()) onSubmit(value) }
    LaunchedEffect(type, key) { focus.requestFocus() }
    BasicTextField(
        value = value,
        onValueChange = { next -> value = if (type == LockType.Pin) next.filter(Char::isDigit) else next },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        textStyle = GalleryTheme.type.title.copy(color = colors.text, textAlign = TextAlign.Center),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (type == LockType.Pin) KeyboardType.NumberPassword else KeyboardType.Password,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { submit() }),
        modifier = Modifier
            .widthIn(min = 220.dp, max = 280.dp)
            .focusRequester(focus)
            .clip(RoundedCornerShape(ControlRadius))
            .background(colors.surface)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    )
    DialogButton(submitLabel, filled = true, enabled = value.isNotEmpty(), onClick = submit)
}

@Composable
private fun LinkText(label: String, onClick: () -> Unit) {
    Text(
        label,
        style = GalleryTheme.type.label,
        color = GalleryTheme.colors.accent,
        modifier = Modifier.clip(RoundedCornerShape(ControlRadius)).clickable(onClick = onClick).padding(8.dp),
    )
}

private var secureScreens = 0

@Composable
private fun SecureWindow() {
    val window = (LocalContext.current as? Activity)?.window
    DisposableEffect(window) {
        if (secureScreens++ == 0) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (--secureScreens == 0) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}
