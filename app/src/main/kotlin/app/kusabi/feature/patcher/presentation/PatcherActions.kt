package app.kusabi.feature.patcher.presentation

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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import app.kusabi.R
import app.kusabi.feature.patcher.domain.RejectedPatchFile.Reason
import app.kusabi.feature.patcher.presentation.PatcherUiState.Failure

internal val ButtonShape = RoundedCornerShape(16.dp)

internal val Failure.isKeyError: Boolean
    get() = this == Failure.InvalidBackup || this == Failure.SigningKey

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
            TextButton(onConfirm, Modifier.heightIn(min = 48.dp), shape = ButtonShape) {
                Text(
                    stringResource(confirm),
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        },
        dismissButton = {
            TextButton(onDismiss, Modifier.heightIn(min = 48.dp), shape = ButtonShape) { Text(stringResource(R.string.cancel)) }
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

@Composable
internal fun SectionHeading(label: Int, modifier: Modifier = Modifier) {
    Text(
        stringResource(label),
        modifier = modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
    )
}
