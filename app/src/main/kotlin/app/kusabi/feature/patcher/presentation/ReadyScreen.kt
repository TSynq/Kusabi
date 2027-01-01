package app.kusabi.feature.patcher.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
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
import app.kusabi.feature.patcher.presentation.PatcherUiState.Action

@Composable
internal fun ReadyScreen(
    state: PatcherUiState,
    onInstall: () -> Unit,
    onAllowInstall: () -> Unit,
    onDiscard: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    PatcherPage(rememberScrollState(), arrangement = Arrangement.SpaceBetween) {
        Spacer(Modifier)
        Column(
            modifier = Modifier.align(Alignment.CenterHorizontally),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier.size(112.dp).background(lineGradient, RoundedCornerShape(32.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_chat),
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = lineIconTint,
                )
                Box(
                    modifier = Modifier.align(Alignment.BottomEnd).size(40.dp)
                        .background(colors.primary, CircleShape).border(4.dp, colors.background, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = colors.onPrimary)
                }
            }
            Text(
                stringResource(R.string.ready_title),
                modifier = Modifier.semantics {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                },
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Medium,
            )
            Text(
                stringResource(R.string.ready_patches, state.selectedPatches.size),
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.error?.takeUnless { it.isKeyError }?.let { PatcherError(it) }
            if (state.action == Action.ALLOW_INSTALL) {
                Guidance(stringResource(R.string.allow_install_description))
                PrimaryAction(R.string.allow_install, onAllowInstall)
            } else {
                PrimaryAction(R.string.install, onInstall)
            }
            TextButton(onDiscard, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = ButtonShape) {
                Text(stringResource(R.string.discard), color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    }
}
