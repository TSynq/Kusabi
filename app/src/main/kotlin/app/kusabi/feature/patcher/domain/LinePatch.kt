package app.kusabi.feature.patcher.domain

enum class LinePatch(val onByDefault: Boolean = true) {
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
    HIDE_HOME_SERVICES,
    HIDE_HOME_RECOMMENDATIONS,
    HIDE_HOME_BIRTHDAYS,
    LEGACY_HOME(onByDefault = false),
    HIDE_RECOMMENDED_ACCOUNTS,
    HIDE_SEARCH_PROMOTIONS,
    HIDE_AI_BUTTONS,
    HIDE_AI_TALK_SUGGESTIONS,
    OPEN_LINKS_IN_BROWSER,
    REMOVE_LINK_TRACKING,
    STOP_USAGE_TRACKING,
    READ_WITHOUT_RECEIPTS(onByDefault = false),
    KEEP_UNSENT_MESSAGES(onByDefault = false),
    USE_MICROG(onByDefault = false),
}

interface PatchSelectionRepository {
    fun load(): Set<LinePatch>

    fun save(selected: Set<LinePatch>)
}
