package app.kusabi.feature.patcher

import app.kusabi.feature.patcher.data.disabledPatchNames
import app.kusabi.feature.patcher.data.selectedFromDisabledNames
import app.kusabi.feature.patcher.domain.LinePatch
import app.kusabi.feature.patcher.domain.LinePatch.HIDE_CHAT_LIST_ADS
import kotlin.test.Test
import kotlin.test.assertEquals

class StoredPatchSelectionTest {
    @Test
    fun `only known disabled names turn patches off`() {
        val all = LinePatch.entries.toSet()
        assertEquals(all, selectedFromDisabledNames(emptySet()))
        assertEquals(all, selectedFromDisabledNames(setOf("REMOVED_PATCH")))
        val selected = all - HIDE_CHAT_LIST_ADS
        assertEquals(selected, selectedFromDisabledNames(setOf(HIDE_CHAT_LIST_ADS.name, "REMOVED_PATCH")))
        assertEquals(setOf(HIDE_CHAT_LIST_ADS.name), disabledPatchNames(selected))
        assertEquals(emptySet(), disabledPatchNames(all))
    }
}
