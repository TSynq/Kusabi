package app.kusabi.feature.patcher.presentation

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kusabi.R
import app.kusabi.feature.patcher.domain.RejectedPatchFile.Reason
import app.kusabi.feature.patcher.domain.TargetApp
import app.kusabi.feature.patcher.presentation.PatcherUiState.Action
import app.kusabi.feature.patcher.presentation.PatcherUiState.Failure
import app.kusabi.feature.patcher.presentation.PatcherUiState.SigningKeyAction
import app.kusabi.feature.patcher.presentation.PatcherUiState.Work

private val ButtonShape = RoundedCornerShape(12.dp)

@Composable
internal fun PatcherActions(
    state: PatcherUiState,
    onPatch: () -> Unit,
    onChooseFile: () -> Unit,
    onInstall: () -> Unit,
    onAllowInstall: () -> Unit,
    onUninstall: () -> Unit,
    onDiscard: () -> Unit,
) {
    val action = state.action
    if (action == null && !state.showFileOption) return

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.showFileOption) {
            when (state.target) {
                is TargetApp.Updatable -> Guidance(stringResource(R.string.update_description))
                is TargetApp.Modified -> {
                    Guidance(stringResource(R.string.replace_modified_description))
                    if (!state.hasSigningKey) Guidance(stringResource(R.string.replace_modified_restore_key))
                }
                else -> Unit
            }
            Text(
                stringResource(R.string.patch_terms_warning),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            if (state.selectedPatches.isEmpty()) Guidance(stringResource(R.string.select_patch_required))
        }
        when (action) {
            Action.PATCH -> PrimaryAction(R.string.patch, onPatch)
            Action.ALLOW_INSTALL -> {
                Guidance(stringResource(R.string.allow_install_description))
                PrimaryAction(R.string.allow_install, onAllowInstall)
            }
            Action.UNINSTALL_ORIGINAL -> {
                WarningCard(
                    R.string.uninstall_backup_title,
                    stringResource(R.string.uninstall_backup_description),
                )
                Guidance(stringResource(R.string.uninstall_description))
                PrimaryAction(R.string.uninstall, onUninstall)
            }
            Action.INSTALL -> PrimaryAction(R.string.install, onInstall)
            null -> if (state.showInstalledSource) PrimaryAction(R.string.patch, onPatch, enabled = false)
        }
        if (state.showFileOption) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.showInstalledSource) {
                    OutlinedButton(
                        onChooseFile,
                        Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        enabled = state.canChooseFile,
                        shape = ButtonShape,
                    ) {
                        Text(stringResource(R.string.patch_file), textAlign = TextAlign.Center)
                    }
                } else {
                    PrimaryAction(R.string.patch_file, onChooseFile, enabled = state.canChooseFile)
                }
                Text(
                    stringResource(R.string.patch_file_description, state.supportedVersions.joinToString()),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (state.canDiscard) {
            TextButton(
                onDiscard,
                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = ButtonShape,
            ) {
                Text(
                    stringResource(R.string.discard),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
internal fun SigningKeyCard(state: PatcherUiState, onSave: () -> Unit, onRestore: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Surface(
        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
        shape = shape,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeading(R.string.signing_key_title)
            val (description, label, onClick) = if (state.hasSigningKey) {
                Triple(R.string.signing_key_save_description, R.string.signing_key_save, onSave)
            } else {
                Triple(R.string.signing_key_restore_description, R.string.signing_key_restore, onRestore)
            }
            Guidance(stringResource(description))
            OutlinedButton(
                onClick,
                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                enabled = state.signingKeyAction != null,
                shape = ButtonShape,
            ) {
                Text(stringResource(label), textAlign = TextAlign.Center)
            }
            val message = when (state.work) {
                Work.BACKING_UP_KEY -> R.string.signing_key_saving
                Work.RESTORING_KEY -> R.string.signing_key_restoring
                else -> when (state.signingKeySuccess) {
                    SigningKeyAction.SAVE -> R.string.signing_key_saved
                    SigningKeyAction.RESTORE -> R.string.signing_key_restored
                    null -> null
                }
            }
            if (message != null) {
                Text(
                    stringResource(message),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun PrimaryAction(label: Int, onClick: () -> Unit, enabled: Boolean = true) {
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled, shape = ButtonShape) {
        Text(stringResource(label), textAlign = TextAlign.Center)
    }
}

@Composable
private fun Guidance(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

@Composable
internal fun PatcherError(error: Failure) {
    val message = when (error) {
        is Failure.File -> stringResource(error.reason.label())
        Failure.InvalidBackup -> stringResource(R.string.signing_key_invalid)
        Failure.SigningKey -> stringResource(R.string.signing_key_failed)
        is Failure.Other -> stringResource(R.string.failed, error.message)
    }
    WarningCard(
        R.string.error_title,
        message,
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun WarningCard(title: Int, message: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colors.errorContainer,
        contentColor = colors.onErrorContainer,
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                painterResource(R.drawable.ic_alert),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionHeading(title)
                Text(message, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
internal fun PatcherDialog(
    title: Int,
    text: String,
    confirm: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title), Modifier.semantics { heading() }) },
        text = { Text(text, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            TextButton(onConfirm, Modifier.heightIn(min = 48.dp)) {
                Text(
                    stringResource(confirm),
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        },
        dismissButton = {
            TextButton(onDismiss, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cancel)) }
        },
    )
}

private fun Reason.label() = when (this) {
    Reason.UNREADABLE -> R.string.file_unreadable
    Reason.NO_BASE -> R.string.file_no_base
    Reason.NOT_ORIGINAL -> R.string.file_not_original
    Reason.ANDROID_TOO_OLD -> R.string.file_android_too_old
    Reason.MISMATCHED_APKS -> R.string.file_mismatched_apks
    Reason.MISSING_SPLITS -> R.string.file_missing_splits
    Reason.UNSUPPORTED_ABI -> R.string.file_unsupported_abi
    Reason.DUPLICATE_NAMES -> R.string.file_duplicate_names
    Reason.NOT_ENOUGH_SPACE -> R.string.file_not_enough_space
    Reason.OLDER_THAN_INSTALLED -> R.string.file_older_than_installed
}
