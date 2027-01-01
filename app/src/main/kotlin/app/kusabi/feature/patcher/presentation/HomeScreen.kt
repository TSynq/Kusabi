package app.kusabi.feature.patcher.presentation

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import app.kusabi.feature.patcher.domain.TargetApp
import app.kusabi.feature.patcher.presentation.PatcherUiState.Action

@Composable
internal fun HomeScreen(
    state: PatcherUiState,
    scroll: ScrollState,
    onOpenPatches: () -> Unit,
    onPatch: () -> Unit,
    onChooseFile: () -> Unit,
    onInstall: () -> Unit,
    onAllowInstall: () -> Unit,
    onUninstall: () -> Unit,
    onDiscard: () -> Unit,
) {
    PatcherPage(scroll, arrangement = Arrangement.SpaceBetween) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            KusabiHeader()
            LineCard(state.target)
            state.error?.takeUnless { it.isKeyError }?.let { PatcherError(it) }
            PatchBox(state, onOpenPatches)
        }
        HomeActions(state, onPatch, onChooseFile, onInstall, onAllowInstall, onUninstall, onDiscard)
    }
}

@Composable
private fun KusabiHeader() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(R.drawable.ic_wedge),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun PatchBox(state: PatcherUiState, onClick: () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp).clip(shape)
            .background(colors.surface).border(1.dp, colors.outline, shape)
            .clickable(role = Role.Button, onClick = onClick).padding(20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.tab_patch),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleLarge,
        )
        PatchCount(state)
        Icon(painterResource(R.drawable.ic_open), contentDescription = null)
    }
}

@Composable
private fun LineCard(target: TargetApp?) {
    val shape = RoundedCornerShape(28.dp)
    val version = when (target) {
        is TargetApp.Updatable -> target.version
        is TargetApp.Modified -> target.version
        is TargetApp.Patchable -> target.version
        is TargetApp.Unsupported -> target.version
        else -> null
    }
    val status = when (target) {
        null -> R.string.line_checking
        TargetApp.NotInstalled -> R.string.line_missing
        is TargetApp.Updatable -> R.string.line_updatable
        is TargetApp.Modified -> R.string.line_modified
        is TargetApp.Patchable -> R.string.line_supported
        is TargetApp.Unsupported -> R.string.line_unsupported
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 112.dp)
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFFB83A17), Color(0xFF84293A), Color(0xFF3A2344))))
            .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
            .padding(20.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).background(Color.Black.copy(alpha = 0.32f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(if (target is TargetApp.Updatable) R.drawable.ic_check else R.drawable.ic_chat),
                contentDescription = null,
                tint = Color(0xFFFFE5DA),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.target_name),
                modifier = Modifier.semantics { heading() },
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            if (!version.isNullOrBlank()) {
                Text(
                    stringResource(R.string.line_version, version),
                    color = Color(0xFFFFE5DA),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                )
            }
            Text(
                stringResource(status),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = Color(0xFFFFE5DA),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun HomeActions(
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

    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.showFileOption) {
            when (state.target) {
                is TargetApp.Updatable -> Guidance(stringResource(R.string.update_description))
                is TargetApp.Modified -> {
                    Guidance(stringResource(R.string.replace_modified_description))
                    if (!state.hasSigningKey) Guidance(stringResource(R.string.replace_modified_restore_key))
                }
                else -> Unit
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    painterResource(R.drawable.ic_alert),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    stringResource(R.string.patch_terms_warning),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (state.selectedPatches.isEmpty()) Guidance(stringResource(R.string.select_patch_required))
        }
        when (action) {
            Action.PATCH -> PrimaryAction(R.string.patch, onPatch)
            Action.ALLOW_INSTALL -> {
                Guidance(stringResource(R.string.allow_install_description))
                PrimaryAction(R.string.allow_install, onAllowInstall)
            }
            Action.UNINSTALL_ORIGINAL -> {
                Guidance(stringResource(R.string.copy_ready))
                PrimaryAction(R.string.uninstall, onUninstall)
            }
            Action.INSTALL -> {
                Guidance(stringResource(R.string.copy_ready))
                PrimaryAction(R.string.install, onInstall)
            }
            null -> if (state.showInstalledSource) PrimaryAction(R.string.patch, onPatch, enabled = false)
        }
        if (state.showFileOption) {
            val fileLabel = if (state.target is TargetApp.Updatable) R.string.patch_file_update else R.string.patch_file
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.showInstalledSource) {
                    OutlinedButton(
                        onChooseFile,
                        Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        enabled = state.canChooseFile,
                        shape = ButtonShape,
                    ) {
                        Text(stringResource(fileLabel), textAlign = TextAlign.Center)
                    }
                } else {
                    PrimaryAction(fileLabel, onChooseFile, enabled = state.canChooseFile)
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
private fun PrimaryAction(label: Int, onClick: () -> Unit, enabled: Boolean = true) {
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled, shape = ButtonShape) {
        Text(stringResource(label), textAlign = TextAlign.Center)
    }
}

@Composable
private fun Guidance(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}
