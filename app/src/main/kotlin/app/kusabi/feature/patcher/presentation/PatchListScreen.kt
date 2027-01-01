package app.kusabi.feature.patcher.presentation

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.kusabi.R
import app.kusabi.feature.patcher.domain.LinePatch

@Composable
internal fun PatchListScreen(state: PatcherUiState, scroll: ScrollState, onBack: () -> Unit, onToggle: (LinePatch) -> Unit) {
    PatcherPage(scroll) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.back))
            }
            PatchCount(state)
        }
        if (!state.canTogglePatches && state.isPatchedReady) {
            Text(
                stringResource(R.string.patches_locked),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        for (patch in LinePatch.entries) {
            val group = when (patch) {
                LinePatch.HIDE_CHAT_LIST_ADS -> R.string.patch_group_ads
                LinePatch.HIDE_NEWS_TAB -> R.string.patch_group_screen
                LinePatch.OPEN_LINKS_IN_BROWSER -> R.string.patch_group_privacy
                else -> null
            }
            if (group != null) GroupHeading(group, Modifier.padding(top = 16.dp, bottom = 4.dp))
            PatchRow(patch, patch in state.selectedPatches, state.canTogglePatches) { onToggle(patch) }
        }
    }
}

@Composable
internal fun PatchCount(state: PatcherUiState) {
    Text(
        stringResource(R.string.patch_count, state.selectedPatches.size, LinePatch.entries.size),
        style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
    )
}

@Composable
private fun PatchRow(patch: LinePatch, checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val (title, note) = when (patch) {
        LinePatch.HIDE_CHAT_LIST_ADS -> R.string.patch_chat_list_ads to R.string.patch_chat_list_note
        LinePatch.HIDE_HOME_ADS -> R.string.patch_home_ads to null
        LinePatch.HIDE_CHAT_ROOM_ADS -> R.string.patch_chat_room_ads to null
        LinePatch.HIDE_ALBUM_ADS -> R.string.patch_album_ads to null
        LinePatch.HIDE_NOTE_ADS -> R.string.patch_note_ads to null
        LinePatch.HIDE_OPENCHAT_ADS -> R.string.patch_openchat_ads to null
        LinePatch.HIDE_WALLET_ADS -> R.string.patch_wallet_ads to R.string.patch_wallet_ads_note
        LinePatch.HIDE_PREMIUM_PROMOTIONS -> R.string.patch_premium_promotions to R.string.patch_premium_promotions_note
        LinePatch.HIDE_NEWS_TAB -> R.string.patch_news_tab to null
        LinePatch.HIDE_WALLET_TAB -> R.string.patch_wallet_tab to null
        LinePatch.HIDE_SHOPPING_TAB -> R.string.patch_shopping_tab to null
        LinePatch.HIDE_MINI_APP_TAB -> R.string.patch_mini_app_tab to null
        LinePatch.HIDE_TAB_LABELS -> R.string.patch_tab_labels to null
        LinePatch.HIDE_AI_BUTTONS -> R.string.patch_ai_buttons to R.string.patch_ai_buttons_note
        LinePatch.HIDE_AI_TALK_SUGGESTIONS -> R.string.patch_ai_talk_suggestions to null
        LinePatch.OPEN_LINKS_IN_BROWSER -> R.string.patch_open_links_in_browser to R.string.patch_open_links_in_browser_note
        LinePatch.STOP_USAGE_TRACKING -> R.string.patch_stop_usage_tracking to R.string.patch_stop_usage_tracking_note
    }
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (note != null) {
                Text(
                    stringResource(note),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
internal fun GroupHeading(label: Int, modifier: Modifier = Modifier) {
    Text(
        stringResource(label),
        modifier = modifier.semantics { heading() },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.titleSmall,
    )
}
