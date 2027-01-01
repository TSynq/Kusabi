package app.kusabi.feature.patcher.presentation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kusabi.R
import app.kusabi.feature.patcher.domain.RejectedPatchFile.Reason
import app.kusabi.feature.patcher.domain.TargetApp
import app.kusabi.feature.patcher.presentation.PatcherUiState.Action
import app.kusabi.feature.patcher.presentation.PatcherUiState.Failure
import app.kusabi.feature.patcher.presentation.PatcherUiState.Work

@Composable
fun PatcherScreen(viewModel: PatcherViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.onIntent(PatcherIntent.PatchFile(it.toString())) }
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

    PatcherContent(
        state = state,
        onPatch = { viewModel.onIntent(PatcherIntent.Patch) },
        onChooseFile = { filePicker.launch(arrayOf("*/*")) },
        onConfirmUnsupportedVersion = { viewModel.onIntent(PatcherIntent.ConfirmUnsupportedVersion) },
        onCancelUnsupportedVersion = { viewModel.onIntent(PatcherIntent.CancelUnsupportedVersion) },
        onInstall = { viewModel.onIntent(PatcherIntent.Install) },
        onAllowInstall = {
            val packageUri = "package:${context.packageName}".toUri()
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri))
        },
        onUninstall = {
            context.startActivity(Intent(Intent.ACTION_DELETE, "package:jp.naver.line.android".toUri()))
        },
    )
}

@Composable
private fun PatcherContent(
    state: PatcherUiState,
    onPatch: () -> Unit,
    onChooseFile: () -> Unit,
    onConfirmUnsupportedVersion: () -> Unit,
    onCancelUnsupportedVersion: () -> Unit,
    onInstall: () -> Unit,
    onAllowInstall: () -> Unit,
    onUninstall: () -> Unit,
) {
    var confirmUninstall by rememberSaveable { mutableStateOf(false) }
    val supportedVersions = state.supportedVersions.joinToString()

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            Text(targetText(state.target), style = MaterialTheme.typography.titleMedium)

            if (state.action == Action.PATCH || state.canChooseFile) {
                Text(stringResource(R.string.patch_description))
            }
            if (state.action == Action.PATCH) ActionButton(R.string.patch, onPatch)
            if (state.canChooseFile) {
                Text(stringResource(R.string.patch_file_description, supportedVersions))
                if (state.action == Action.PATCH) {
                    OutlinedButton(onChooseFile, Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.patch_file))
                    }
                } else {
                    ActionButton(R.string.patch_file, onChooseFile)
                }
            }

            when (state.action) {
                Action.ALLOW_INSTALL -> {
                    Text(stringResource(R.string.allow_install_description))
                    ActionButton(R.string.allow_install, onAllowInstall)
                }
                Action.UNINSTALL_ORIGINAL -> {
                    Text(stringResource(R.string.uninstall_description))
                    ActionButton(R.string.uninstall) { confirmUninstall = true }
                }
                Action.INSTALL -> {
                    Text(stringResource(R.string.install_description))
                    ActionButton(R.string.install, onInstall)
                }
                Action.PATCH, null -> Unit
            }

            state.work?.let { work ->
                Text(
                    stringResource(
                        when (work) {
                            Work.CHECKING_FILE -> R.string.checking_file
                            Work.PATCHING -> R.string.patching
                            Work.SIGNING -> R.string.signing
                            Work.INSTALLING -> R.string.installing
                        },
                    ),
                )
                // shortcut: work stops if Android closes the app, use a foreground service if that happens in practice
                LinearProgressIndicator(Modifier.fillMaxWidth().keepScreenOn())
            }

            state.error?.let { error ->
                val message = when (error) {
                    is Failure.File -> fileErrorText(error.reason)
                    is Failure.Other -> stringResource(R.string.failed, error.message)
                }
                Text(message, color = MaterialTheme.colorScheme.error)
            }
        }
    }

    state.versionWarning?.let { warning ->
        AlertDialog(
            onDismissRequest = onCancelUnsupportedVersion,
            title = { Text(stringResource(R.string.unsupported_version_title)) },
            text = {
                Text(
                    stringResource(R.string.unsupported_version_warning, warning.version, supportedVersions),
                )
            },
            confirmButton = {
                TextButton(onClick = onConfirmUnsupportedVersion) {
                    Text(stringResource(R.string.unsupported_version_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelUnsupportedVersion) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (confirmUninstall && state.action == Action.UNINSTALL_ORIGINAL) {
        AlertDialog(
            onDismissRequest = { confirmUninstall = false },
            title = { Text(stringResource(R.string.uninstall_confirm_title)) },
            text = { Text(stringResource(R.string.uninstall_confirm_text)) },
            confirmButton = {
                TextButton(onClick = { confirmUninstall = false; onUninstall() }) {
                    Text(stringResource(R.string.uninstall_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmUninstall = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun fileErrorText(reason: Reason) = when (reason) {
    Reason.UNREADABLE -> stringResource(R.string.file_unreadable)
    Reason.NO_BASE -> stringResource(R.string.file_no_base)
    Reason.NOT_ORIGINAL -> stringResource(R.string.file_not_original)
    Reason.ANDROID_TOO_OLD -> stringResource(R.string.file_android_too_old)
    Reason.MISMATCHED_APKS -> stringResource(R.string.file_mismatched_apks)
    Reason.MISSING_SPLITS -> stringResource(R.string.file_missing_splits)
    Reason.UNSUPPORTED_ABI -> stringResource(R.string.file_unsupported_abi)
    Reason.DUPLICATE_NAMES -> stringResource(R.string.file_duplicate_names)
    Reason.NOT_ENOUGH_SPACE -> stringResource(R.string.file_not_enough_space)
}

@Composable
private fun ActionButton(text: Int, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth()) { Text(stringResource(text)) }
}

@Composable
private fun targetText(target: TargetApp?) = when (target) {
    null -> stringResource(R.string.target_checking)
    TargetApp.NotInstalled -> stringResource(R.string.target_not_installed)
    is TargetApp.Modified -> stringResource(R.string.target_modified, target.version)
    is TargetApp.Unsupported -> stringResource(R.string.target_unsupported, target.version)
    is TargetApp.Patchable -> stringResource(R.string.target_patchable, target.version)
}
