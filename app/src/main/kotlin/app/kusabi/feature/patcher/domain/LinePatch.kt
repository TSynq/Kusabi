package app.kusabi.feature.patcher.domain

enum class LinePatch {
    HIDE_CHAT_LIST_ADS,
    HIDE_HOME_ADS,
    HIDE_CHAT_ROOM_ADS,
    HIDE_ALBUM_ADS,
    HIDE_NOTE_ADS,
    HIDE_OPENCHAT_ADS,
    HIDE_WALLET_ADS,
    HIDE_PREMIUM_PROMOTIONS,
    HIDE_NEWS_TAB,
    HIDE_WALLET_TAB,
    HIDE_SHOPPING_TAB,
    HIDE_MINI_APP_TAB,
    HIDE_TAB_LABELS,
    HIDE_AI_BUTTONS,
    HIDE_AI_TALK_SUGGESTIONS,
    OPEN_LINKS_IN_BROWSER,
    STOP_USAGE_TRACKING,
}

interface PatchSelectionRepository {
    fun load(): Set<LinePatch>

    fun save(selected: Set<LinePatch>)
}
