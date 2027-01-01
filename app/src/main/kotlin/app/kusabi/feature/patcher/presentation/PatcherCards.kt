package app.kusabi.feature.patcher.presentation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.kusabi.R
import app.kusabi.feature.patcher.domain.LinePatch
import app.kusabi.feature.patcher.domain.TargetApp
import app.kusabi.feature.patcher.presentation.PatcherUiState.Step
import app.kusabi.feature.patcher.presentation.PatcherUiState.Work

@Composable
internal fun KusabiHeader() {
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
internal fun LineCard(target: TargetApp?) {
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
                color = Color(0xFFFFE5DA),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
internal fun PatchesCard(state: PatcherUiState, onToggle: (LinePatch) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    Surface(
        modifier = Modifier.fillMaxWidth().border(1.dp, colors.outlineVariant, shape),
        shape = shape,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeading(R.string.patches_title)
            for (patch in LinePatch.entries) {
                val group = when (patch) {
                    LinePatch.HIDE_CHAT_LIST_ADS -> R.string.patch_group_ads
                    LinePatch.HIDE_NEWS_TAB -> R.string.patch_group_screen
                    LinePatch.OPEN_LINKS_IN_BROWSER -> R.string.patch_group_privacy
                    else -> null
                }
                group?.let {
                    Text(
                        stringResource(it),
                        modifier = Modifier.semantics { heading() },
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                val (title, description) = when (patch) {
                    LinePatch.HIDE_CHAT_LIST_ADS -> R.string.patch_chat_list_ads to R.string.patch_chat_list_note
                    LinePatch.HIDE_HOME_ADS -> R.string.patch_home_ads to R.string.patch_home_ads_note
                    LinePatch.HIDE_CHAT_ROOM_ADS -> R.string.patch_chat_room_ads to R.string.patch_chat_room_ads_note
                    LinePatch.HIDE_ALBUM_ADS -> R.string.patch_album_ads to R.string.patch_album_ads_note
                    LinePatch.HIDE_NOTE_ADS -> R.string.patch_note_ads to R.string.patch_note_ads_note
                    LinePatch.HIDE_OPENCHAT_ADS -> R.string.patch_openchat_ads to R.string.patch_openchat_ads_note
                    LinePatch.HIDE_WALLET_ADS -> R.string.patch_wallet_ads to R.string.patch_wallet_ads_note
                    LinePatch.HIDE_PREMIUM_PROMOTIONS -> R.string.patch_premium_promotions to R.string.patch_premium_promotions_note
                    LinePatch.HIDE_NEWS_TAB -> R.string.patch_news_tab to R.string.patch_news_tab_note
                    LinePatch.HIDE_WALLET_TAB -> R.string.patch_wallet_tab to R.string.patch_wallet_tab_note
                    LinePatch.HIDE_SHOPPING_TAB -> R.string.patch_shopping_tab to R.string.patch_shopping_tab_note
                    LinePatch.HIDE_MINI_APP_TAB -> R.string.patch_mini_app_tab to R.string.patch_mini_app_tab_note
                    LinePatch.HIDE_TAB_LABELS -> R.string.patch_tab_labels to R.string.patch_tab_labels_note
                    LinePatch.HIDE_AI_BUTTONS -> R.string.patch_ai_buttons to R.string.patch_ai_buttons_note
                    LinePatch.HIDE_AI_TALK_SUGGESTIONS -> R.string.patch_ai_talk_suggestions to R.string.patch_ai_talk_suggestions_note
                    LinePatch.OPEN_LINKS_IN_BROWSER -> R.string.patch_open_links_in_browser to R.string.patch_open_links_in_browser_note
                    LinePatch.STOP_USAGE_TRACKING -> R.string.patch_stop_usage_tracking to R.string.patch_stop_usage_tracking_note
                }
                val checked = patch in state.selectedPatches
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                        value = checked,
                        enabled = state.canTogglePatches,
                        role = Role.Checkbox,
                        onValueChange = { onToggle(patch) },
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = checked, onCheckedChange = null, enabled = state.canTogglePatches)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(title),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            stringResource(description),
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PatchSteps(state: PatcherUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeading(R.string.steps_title, Modifier.padding(bottom = 4.dp))
        for (step in Step.entries) {
            val current = state.currentStep == step
            PatchStepRow(
                step = step,
                done = state.isStepDone(step),
                skipped = step == Step.UNINSTALL && state.skipsUninstall,
                current = current,
                work = state.work.takeIf { current && it != Work.BACKING_UP_KEY && it != Work.RESTORING_KEY },
            )
        }
        if (state.currentStep == Step.COPY) {
            Text(
                stringResource(R.string.patch_copy_description),
                modifier = Modifier.padding(top = 4.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun PatchStepRow(step: Step, done: Boolean, skipped: Boolean, current: Boolean, work: Work?) {
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(
        if (current) colors.primaryContainer else colors.surface,
        animationSpec = tween(140),
        label = "step background",
    )
    val ink = if (current) colors.onPrimaryContainer else colors.onSurface
    val (label, icon) = when (step) {
        Step.COPY -> R.string.step_copy to R.drawable.ic_copy
        Step.UNINSTALL -> R.string.step_uninstall to R.drawable.ic_uninstall
        Step.INSTALL -> R.string.step_install to R.drawable.ic_install
    }
    val status = when {
        skipped -> R.string.step_uninstall_skipped
        done -> R.string.step_done
        current -> R.string.step_current
        else -> R.string.step_upcoming
    }
    Surface(shape = RoundedCornerShape(16.dp), color = background, contentColor = ink) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .then(if (work != null) Modifier.keepScreenOn() else Modifier)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(32.dp).background(colors.surfaceVariant, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(if (done) R.drawable.ic_check else icon),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = colors.onSurface,
                )
            }
            Column(
                modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {
                    if (work != null) liveRegion = LiveRegionMode.Polite
                },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(work?.label() ?: status),
                    color = if (current) ink else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
                if (work != null) {
                    Box(
                        Modifier.fillMaxWidth().height(4.dp).progressSemantics()
                            .background(ink.copy(alpha = 0.18f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.fillMaxWidth(0.32f).height(4.dp).background(ink, CircleShape))
                    }
                }
            }
        }
    }
}

private fun Work.label() = when (this) {
    Work.CHECKING_FILE -> R.string.checking_file
    Work.PATCHING -> R.string.patching
    Work.SIGNING -> R.string.signing
    Work.INSTALLING -> R.string.installing
    Work.DISCARDING -> R.string.discarding
    Work.BACKING_UP_KEY -> R.string.signing_key_saving
    Work.RESTORING_KEY -> R.string.signing_key_restoring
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
