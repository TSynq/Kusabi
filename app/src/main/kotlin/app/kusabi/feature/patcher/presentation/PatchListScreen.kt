package app.kusabi.feature.patcher.presentation

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.kusabi.R
import app.kusabi.feature.patcher.domain.LinePatch

private val patchRowInset = 8.dp
private val patchRowGap = 12.dp
private val patchBoxSize = 26.dp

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
        for (patch in LinePatch.entries) {
            val group = when (patch) {
                LinePatch.HIDE_CHAT_LIST_ADS -> R.string.patch_group_ads
                LinePatch.HIDE_NEWS_TAB -> R.string.patch_group_screen
                LinePatch.OPEN_LINKS_IN_BROWSER -> R.string.patch_group_privacy
                LinePatch.USE_MICROG -> R.string.patch_group_account
                else -> null
            }
            if (group != null) {
                GroupHeading(group, Modifier.padding(top = 16.dp, bottom = 4.dp))
            } else {
                HorizontalDivider(
                    modifier = Modifier.padding(start = patchRowInset + patchBoxSize + patchRowGap),
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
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
        LinePatch.HIDE_HOME_SERVICES -> R.string.patch_home_services to null
        LinePatch.HIDE_HOME_RECOMMENDATIONS -> R.string.patch_home_recommendations to R.string.patch_home_recommendations_note
        LinePatch.HIDE_HOME_BIRTHDAYS -> R.string.patch_home_birthdays to null
        LinePatch.LEGACY_HOME -> R.string.patch_legacy_home to R.string.patch_legacy_home_note
        LinePatch.HIDE_RECOMMENDED_ACCOUNTS -> R.string.patch_recommended_accounts to R.string.patch_recommended_accounts_note
        LinePatch.HIDE_SEARCH_PROMOTIONS -> R.string.patch_search_promotions to R.string.patch_search_promotions_note
        LinePatch.HIDE_AI_BUTTONS -> R.string.patch_ai_buttons to R.string.patch_ai_buttons_note
        LinePatch.HIDE_AI_TALK_SUGGESTIONS -> R.string.patch_ai_talk_suggestions to null
        LinePatch.OPEN_LINKS_IN_BROWSER -> R.string.patch_open_links_in_browser to R.string.patch_open_links_in_browser_note
        LinePatch.REMOVE_LINK_TRACKING -> R.string.patch_link_tracking to R.string.patch_link_tracking_note
        LinePatch.STOP_USAGE_TRACKING -> R.string.patch_stop_usage_tracking to R.string.patch_stop_usage_tracking_note
        LinePatch.READ_WITHOUT_RECEIPTS -> R.string.patch_read_without_receipts to R.string.patch_read_without_receipts_note
        LinePatch.KEEP_UNSENT_MESSAGES -> R.string.patch_keep_unsent_messages to null
        LinePatch.USE_MICROG -> R.string.patch_use_microg to R.string.patch_use_microg_note
    }
    CheckboxRow(stringResource(title), checked, enabled, onToggle) {
        if (note != null) CheckboxNote(stringResource(note))
    }
}

@Composable
internal fun CheckboxRow(
    title: String,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    notes: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = patchRowInset, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(patchRowGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PatchCheckbox(checked, enabled)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            notes()
        }
    }
}

@Composable
internal fun CheckboxNote(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun PatchCheckbox(checked: Boolean, enabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    val modifier = Modifier.size(patchBoxSize).alpha(if (enabled) 1f else 0.38f)
    Box(
        modifier = if (checked) modifier.background(colors.primary, shape)
        else modifier.border(2.dp, colors.outline, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                painterResource(R.drawable.ic_check),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = colors.onPrimary,
            )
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
