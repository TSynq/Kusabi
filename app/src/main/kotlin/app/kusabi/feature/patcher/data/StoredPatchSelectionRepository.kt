package app.kusabi.feature.patcher.data

import android.content.Context
import app.kusabi.feature.patcher.domain.LinePatch
import app.kusabi.feature.patcher.domain.PatchSelectionRepository

private const val DISABLED_PATCHES = "disabled_patches"

internal fun selectedFromDisabledNames(names: Set<String>): Set<LinePatch> =
    LinePatch.entries.filterNot { it.name in names }.toSet()

internal fun disabledPatchNames(selected: Set<LinePatch>): Set<String> =
    LinePatch.entries.filterNot { it in selected }.map { it.name }.toSet()

class StoredPatchSelectionRepository(context: Context) : PatchSelectionRepository {
    private val preferences = context.getSharedPreferences("patcher", Context.MODE_PRIVATE)

    override fun load(): Set<LinePatch> =
        selectedFromDisabledNames(preferences.getStringSet(DISABLED_PATCHES, null).orEmpty())

    override fun save(selected: Set<LinePatch>) {
        preferences.edit().putStringSet(DISABLED_PATCHES, disabledPatchNames(selected)).apply()
    }
}
