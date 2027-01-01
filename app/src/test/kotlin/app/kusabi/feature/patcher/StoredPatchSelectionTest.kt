package app.kusabi.feature.patcher

import app.kusabi.feature.patcher.data.nonDefaultPatchNames
import app.kusabi.feature.patcher.data.selectedFromNonDefaultNames
import app.kusabi.feature.patcher.domain.LinePatch
import app.kusabi.feature.patcher.domain.LinePatch.HIDE_CHAT_LIST_ADS
import app.kusabi.feature.patcher.domain.LinePatch.LEGACY_HOME
import kotlin.test.Test
import kotlin.test.assertEquals

class StoredPatchSelectionTest {
    @Test
    fun `new installs select every patch except Legacy Home`() {
        val defaults = LinePatch.entries.toSet() - LEGACY_HOME
        assertEquals(defaults, selectedFromNonDefaultNames(emptySet()))
        assertEquals(defaults, selectedFromNonDefaultNames(setOf("REMOVED_PATCH")))
        assertEquals(emptySet(), nonDefaultPatchNames(defaults))
    }

    @Test
    fun `stored choices toggle patches relative to their defaults`() {
        val all = LinePatch.entries.toSet()
        assertEquals(all - LEGACY_HOME - HIDE_CHAT_LIST_ADS, selectedFromNonDefaultNames(setOf(HIDE_CHAT_LIST_ADS.name)))
        val selected = all - HIDE_CHAT_LIST_ADS
        val names = nonDefaultPatchNames(selected)
        assertEquals(setOf(LEGACY_HOME.name, HIDE_CHAT_LIST_ADS.name), names)
        assertEquals(selected, selectedFromNonDefaultNames(names))
    }
}
