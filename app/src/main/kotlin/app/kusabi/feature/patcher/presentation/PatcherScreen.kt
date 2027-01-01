package app.kusabi.feature.patcher.presentation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import app.kusabi.feature.patcher.presentation.PatcherUiState.Work

@Composable
fun PatcherScreen(viewModel: PatcherViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmUninstall by rememberSaveable { mutableStateOf(false) }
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

    Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                KusabiHeader()
                Text(
                    text = stringResource(state.headline()),
                    modifier = Modifier.semantics {
                        heading()
                        liveRegion = LiveRegionMode.Polite
                    },
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                )
                LineCard(state.target)
                state.error?.let { PatcherError(it) }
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
                SigningKeyCard(
                    state,
                    onSave = { backupCreator.launch("kusabi-signing-key.keystore") },
                    onRestore = { backupPicker.launch(arrayOf("*/*")) },
                )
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

private fun PatcherUiState.headline(): Int = when {
    work == Work.BACKING_UP_KEY -> R.string.signing_key_saving
    work == Work.RESTORING_KEY -> R.string.signing_key_restoring
    target == null -> R.string.target_checking
    isFinished -> R.string.headline_done
    work != null -> when (work) {
        PatcherUiState.Work.INSTALLING -> R.string.headline_installing
        PatcherUiState.Work.DISCARDING -> R.string.headline_discarding
        else -> R.string.headline_copying
    }
    action == Action.ALLOW_INSTALL -> R.string.headline_permission
    action == Action.UNINSTALL_ORIGINAL -> R.string.step_uninstall
    action == Action.INSTALL -> R.string.headline_install
    target == TargetApp.NotInstalled -> R.string.headline_choose_file
    else -> R.string.step_copy
}
