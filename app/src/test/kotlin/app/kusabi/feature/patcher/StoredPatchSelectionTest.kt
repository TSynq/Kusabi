package app.kusabi.feature.patcher

import app.kusabi.feature.patcher.data.nonDefaultPatchNames
import app.kusabi.feature.patcher.data.selectedFromNonDefaultNames
import app.kusabi.feature.patcher.domain.LinePatch
import app.kusabi.feature.patcher.domain.LinePatch.HIDE_CHAT_LIST_ADS
import app.kusabi.feature.patcher.domain.LinePatch.KEEP_UNSENT_MESSAGES
import app.kusabi.feature.patcher.domain.LinePatch.LEGACY_HOME
import app.kusabi.feature.patcher.domain.LinePatch.READ_WITHOUT_RECEIPTS
import app.kusabi.feature.patcher.domain.LinePatch.USE_MICROG
import kotlin.test.Test
import kotlin.test.assertEquals

class StoredPatchSelectionTest {
    private val optInPatches = setOf(LEGACY_HOME, READ_WITHOUT_RECEIPTS, KEEP_UNSENT_MESSAGES, USE_MICROG)

    @Test
    fun `new installs skip opt-in patches`() {
        val defaults = LinePatch.entries.toSet() - optInPatches
        assertEquals(defaults, selectedFromNonDefaultNames(emptySet()))
        assertEquals(defaults, selectedFromNonDefaultNames(setOf("REMOVED_PATCH")))
        assertEquals(emptySet(), nonDefaultPatchNames(defaults))
    }

    @Test
    fun `stored choices toggle patches relative to their defaults`() {
        val all = LinePatch.entries.toSet()
        assertEquals(all - optInPatches - HIDE_CHAT_LIST_ADS, selectedFromNonDefaultNames(setOf(HIDE_CHAT_LIST_ADS.name)))
        val selected = all - HIDE_CHAT_LIST_ADS
        val names = nonDefaultPatchNames(selected)
        assertEquals((optInPatches + HIDE_CHAT_LIST_ADS).map { it.name }.toSet(), names)
        assertEquals(selected, selectedFromNonDefaultNames(names))
    }
}
