package app.kusabi.feature.patcher.data

import android.content.Context
import app.kusabi.feature.patcher.domain.LinePatch
import app.kusabi.feature.patcher.domain.PatchSelectionRepository

private const val NON_DEFAULT_PATCHES = "disabled_patches"

internal fun selectedFromNonDefaultNames(names: Set<String>): Set<LinePatch> =
    LinePatch.entries.filter { it.onByDefault != (it.name in names) }.toSet()

internal fun nonDefaultPatchNames(selected: Set<LinePatch>): Set<String> =
    LinePatch.entries.filter { it.onByDefault != (it in selected) }.map { it.name }.toSet()

class StoredPatchSelectionRepository(context: Context) : PatchSelectionRepository {
    private val preferences = context.getSharedPreferences("patcher", Context.MODE_PRIVATE)

    override fun load(): Set<LinePatch> =
        selectedFromNonDefaultNames(preferences.getStringSet(NON_DEFAULT_PATCHES, null).orEmpty())

    override fun save(selected: Set<LinePatch>) {
        preferences.edit().putStringSet(NON_DEFAULT_PATCHES, nonDefaultPatchNames(selected)).apply()
    }
}
