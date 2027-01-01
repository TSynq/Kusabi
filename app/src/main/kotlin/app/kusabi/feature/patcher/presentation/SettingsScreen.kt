package app.kusabi.feature.patcher.presentation

import android.text.format.Formatter
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kusabi.R
import app.kusabi.feature.patcher.presentation.PatcherUiState.SigningKeyAction
import app.kusabi.feature.patcher.presentation.PatcherUiState.Work

@Composable
internal fun SettingsScreen(
    state: PatcherUiState,
    scroll: ScrollState,
    onSave: () -> Unit,
    onRestore: () -> Unit,
    onToggleKeepOriginal: () -> Unit,
) {
    PatcherPage(scroll, arrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            stringResource(R.string.tab_settings),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
        )
        state.error?.takeIf { it.isKeyError }?.let { PatcherError(it) }
        SigningKeyGroup(state, onSave, onRestore)
        Column {
            GroupHeading(R.string.original_title)
            CheckboxRow(
                stringResource(R.string.keep_original), state.keepsOriginal, state.work == null, onToggleKeepOriginal,
            ) {
                CheckboxNote(stringResource(R.string.keep_original_note))
                state.keptOriginal?.let {
                    val size = Formatter.formatShortFileSize(LocalContext.current, it.bytes)
                    CheckboxNote(stringResource(R.string.kept_original, it.version, size))
                }
            }
        }
        Column {
            GroupHeading(R.string.settings_about)
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.supported_line),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    state.supportedVersions.joinToString(),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.End,
                    style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                )
            }
            Text(
                stringResource(R.string.patch_terms_warning),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun SigningKeyGroup(state: PatcherUiState, onSave: () -> Unit, onRestore: () -> Unit) {
    val (description, label, onClick) = if (state.hasSigningKey) {
        Triple(R.string.signing_key_save_description, R.string.signing_key_save, onSave)
    } else {
        Triple(R.string.signing_key_restore_description, R.string.signing_key_restore, onRestore)
    }
    val enabled = state.signingKeyAction != null
    val colors = MaterialTheme.colorScheme
    val ink = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f)
    Column {
        GroupHeading(R.string.signing_key_title)
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(label),
                modifier = Modifier.weight(1f),
                color = ink,
                style = MaterialTheme.typography.bodyLarge,
            )
            Icon(painterResource(R.drawable.ic_open), contentDescription = null, tint = ink)
        }
        Text(
            stringResource(description),
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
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
                modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
