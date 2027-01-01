package app.kusabi.feature.patcher.domain

enum class LinePatch { HIDE_CHAT_LIST_ADS }

interface PatchSelectionRepository {
    fun load(): Set<LinePatch>

    fun save(selected: Set<LinePatch>)
}
