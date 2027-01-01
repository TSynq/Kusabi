package app.kusabi.feature.patcher.presentation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kusabi.R
import app.kusabi.feature.patcher.presentation.PatcherUiState.Work
import kotlin.math.roundToInt

@Composable
internal fun WorkScreen(state: PatcherUiState, work: Work) {
    val colors = MaterialTheme.colorScheme
    val progress = state.progress
    PatcherPage(
        rememberScrollState(),
        modifier = Modifier.keepScreenOn(),
        arrangement = Arrangement.SpaceBetween,
    ) { viewportHeight ->
        Spacer(Modifier)
        Column(
            modifier = Modifier.align(Alignment.CenterHorizontally),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val minimumRingSize = (144.dp * LocalDensity.current.fontScale).coerceAtMost(240.dp)
            val ringSize = (viewportHeight - 140.dp).coerceIn(minimumRingSize, 240.dp)
            Box(Modifier.size(ringSize), contentAlignment = Alignment.Center) {
                if (progress == null) {
                    CircularProgressIndicator(
                        modifier = Modifier.matchParentSize(),
                        color = colors.primary,
                        strokeWidth = 10.dp,
                        trackColor = colors.surfaceVariant,
                        strokeCap = StrokeCap.Round,
                    )
                } else {
                    val animated = remember { Animatable(progress.start) }
                    LaunchedEffect(progress) {
                        animated.animateTo(progress.start, tween(600))
                        // The long parts report nothing, so move slowly towards the next report.
                        animated.animateTo(progress.endInclusive, tween(30_000, easing = LinearOutSlowInEasing))
                    }
                    CircularProgressIndicator(
                        progress = { animated.value },
                        modifier = Modifier.matchParentSize(),
                        color = colors.primary,
                        strokeWidth = 10.dp,
                        trackColor = colors.surfaceVariant,
                        strokeCap = StrokeCap.Round,
                    )
                    Column(
                        modifier = Modifier.padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            stringResource(R.string.percent, (animated.value * 100).roundToInt()),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            stringResource(R.string.patches_done, state.donePatches, state.selectedPatches.size),
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
            Text(
                stringResource(if (work == Work.PATCHING && state.donePatches == 0) R.string.reading else work.label()),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.primary,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium,
            )
        }
        if (progress != null) {
            Text(
                stringResource(R.string.keep_open),
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 16.dp),
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            Spacer(Modifier)
        }
    }
}

private fun Work.label() = when (this) {
    Work.CHECKING_FILE -> R.string.checking_file
    Work.PATCHING -> R.string.patching
    Work.WRITING -> R.string.writing
    Work.SIGNING -> R.string.signing
    Work.INSTALLING -> R.string.installing
    Work.DISCARDING -> R.string.discarding
    Work.CHANGING_ORIGINAL_SETTING -> R.string.keep_original
    Work.BACKING_UP_KEY -> R.string.signing_key_saving
    Work.RESTORING_KEY -> R.string.signing_key_restoring
}
