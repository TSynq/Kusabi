package app.kusabi.feature.patcher.presentation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kusabi.R
import app.kusabi.feature.patcher.domain.TargetApp
import app.kusabi.feature.patcher.presentation.PatcherUiState.Action
import app.kusabi.feature.patcher.presentation.PatcherUiState.Failure
import app.kusabi.feature.patcher.presentation.PatcherUiState.Work

@Composable
fun PatcherScreen(viewModel: PatcherViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmUninstall by rememberSaveable { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    val patchScroll = rememberScrollState()
    val settingsScroll = rememberScrollState()
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.onIntent(PatcherIntent.PatchFile(it.toString())) }
    }
    val backupCreator = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        uri?.let { viewModel.onIntent(PatcherIntent.BackUpSigningKey(it.toString())) }
    }
    val backupPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.onIntent(PatcherIntent.RestoreSigningKey(it.toString())) }
    }

    // LINE can be installed, updated or removed while Kusabi is in the background.
    LifecycleResumeEffect(viewModel) {
        viewModel.onIntent(PatcherIntent.Refresh)
        onPauseOrDispose { }
    }
    // Kusabi can be resumed before Android has finished removing LINE.
    DisposableEffect(viewModel) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = viewModel.onIntent(PatcherIntent.Refresh)
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    LaunchedEffect(state.action, state.target != null) {
        if (state.target != null && state.action != Action.UNINSTALL_ORIGINAL) confirmUninstall = false
    }
    BackHandler(enabled = settingsOpen) { settingsOpen = false }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            NavigationBar(
                windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
            ) {
                NavigationBarItem(
                    selected = !settingsOpen,
                    onClick = { settingsOpen = false },
                    icon = { Icon(painterResource(R.drawable.ic_patch), contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_patch)) },
                )
                NavigationBarItem(
                    selected = settingsOpen,
                    onClick = { settingsOpen = true },
                    icon = { Icon(painterResource(R.drawable.ic_settings), contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_settings)) },
                )
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .verticalScroll(if (settingsOpen) settingsScroll else patchScroll)
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val error = state.error
                val signingKeyError = error == Failure.InvalidBackup || error == Failure.SigningKey
                if (settingsOpen) {
                    PatcherHeadline(R.string.tab_settings)
                    if (error != null && signingKeyError) PatcherError(error)
                    SigningKeyCard(
                        state,
                        onSave = { backupCreator.launch("kusabi-signing-key.keystore") },
                        onRestore = { backupPicker.launch(arrayOf("*/*")) },
                    )
                } else {
                    KusabiHeader()
                    PatcherHeadline(state.headline())
                    LineCard(state.target)
                    if (error != null && !signingKeyError) PatcherError(error)
                    PatchesCard(state) { viewModel.onIntent(PatcherIntent.TogglePatch(it)) }
                    PatchSteps(state)
                    PatcherActions(
                        state = state,
                        onPatch = { viewModel.onIntent(PatcherIntent.Patch) },
                        onChooseFile = { filePicker.launch(arrayOf("*/*")) },
                        onInstall = { viewModel.onIntent(PatcherIntent.Install) },
                        onAllowInstall = {
                            val packageUri = "package:${context.packageName}".toUri()
                            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri))
                        },
                        onUninstall = { confirmUninstall = true },
                        onDiscard = { viewModel.onIntent(PatcherIntent.RequestDiscard) },
                    )
                }
            }
        }
    }

    state.versionWarning?.let { warning ->
        PatcherDialog(
            title = R.string.unsupported_version_title,
            text = stringResource(
                R.string.unsupported_version_warning, warning.version, state.supportedVersions.joinToString(),
            ) + if (state.skipsUninstall) "" else stringResource(R.string.unsupported_version_uninstall_warning),
            confirm = R.string.unsupported_version_confirm,
            onConfirm = { viewModel.onIntent(PatcherIntent.ConfirmUnsupportedVersion) },
            onDismiss = { viewModel.onIntent(PatcherIntent.CancelUnsupportedVersion) },
        )
    }
    if (confirmUninstall && state.action == Action.UNINSTALL_ORIGINAL && !state.showDiscardConfirmation) {
        PatcherDialog(
            title = R.string.uninstall_confirm_title,
            text = stringResource(R.string.uninstall_confirm_text),
            confirm = R.string.uninstall_confirm,
            destructive = true,
            onConfirm = {
                confirmUninstall = false
                if (viewModel.uiState.value.action == Action.UNINSTALL_ORIGINAL) {
                    context.startActivity(Intent(Intent.ACTION_DELETE, "package:jp.naver.line.android".toUri()))
                }
            },
            onDismiss = { confirmUninstall = false },
        )
    }
    if (state.showDiscardConfirmation) {
        PatcherDialog(
            title = R.string.discard_confirm_title,
            text = stringResource(
                if (state.target == TargetApp.NotInstalled) R.string.discard_confirm_no_line
                else R.string.discard_confirm_text,
            ),
            confirm = R.string.discard_confirm,
            destructive = true,
            onConfirm = { viewModel.onIntent(PatcherIntent.ConfirmDiscard) },
            onDismiss = { viewModel.onIntent(PatcherIntent.CancelDiscard) },
        )
    }
}

@Composable
private fun PatcherHeadline(label: Int) {
    Text(
        text = stringResource(label),
        modifier = Modifier.semantics {
            heading()
            liveRegion = LiveRegionMode.Polite
        },
        style = MaterialTheme.typography.headlineLarge,
        fontWeight = FontWeight.Bold,
    )
}

internal fun PatcherUiState.headline(): Int {
    val state = when (work) {
        Work.BACKING_UP_KEY, Work.RESTORING_KEY -> copy(work = null)
        else -> this
    }
    return when {
        state.target == null -> R.string.target_checking
        state.isFinished -> R.string.headline_done
        state.work != null -> when (state.work) {
            Work.INSTALLING -> R.string.headline_installing
            Work.DISCARDING -> R.string.headline_discarding
            else -> R.string.headline_copying
        }
        state.action == Action.ALLOW_INSTALL -> R.string.headline_permission
        state.action == Action.UNINSTALL_ORIGINAL -> R.string.step_uninstall
        state.action == Action.INSTALL -> R.string.headline_install
        state.target == TargetApp.NotInstalled -> R.string.headline_choose_file
        else -> R.string.step_copy
    }
}
