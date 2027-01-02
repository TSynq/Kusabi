package app.kusabi.patches.line

import app.kusabi.patches.line.account.useMicroGPatch
import app.kusabi.patches.line.ads.hideAlbumAdsPatch
import app.kusabi.patches.line.ads.hideChatListAdsPatch
import app.kusabi.patches.line.ads.hideChatRoomAdsPatch
import app.kusabi.patches.line.ads.hideHomeAdsPatch
import app.kusabi.patches.line.ads.hideNoteAdsPatch
import app.kusabi.patches.line.ads.hideOpenChatAdsPatch
import app.kusabi.patches.line.ads.hidePremiumPromotionsPatch
import app.kusabi.patches.line.ads.hideWalletAdsPatch
import app.kusabi.patches.line.privacy.keepUnsentMessagesPatch
import app.kusabi.patches.line.privacy.openLinksInBrowserPatch
import app.kusabi.patches.line.privacy.readWithoutReceiptsPatch
import app.kusabi.patches.line.privacy.removeLinkTrackingPatch
import app.kusabi.patches.line.privacy.stopUsageTrackingPatch
import app.kusabi.patches.line.screen.hideAiButtonsPatch
import app.kusabi.patches.line.screen.hideAiTalkSuggestionsPatch
import app.kusabi.patches.line.screen.hideMiniAppTabPatch
import app.kusabi.patches.line.screen.hideNewsTabPatch
import app.kusabi.patches.line.screen.hideShoppingTabPatch
import app.kusabi.patches.line.screen.hideTabLabelsPatch
import app.kusabi.patches.line.screen.hideHomeServicesPatch
import app.kusabi.patches.line.screen.hideHomeRecommendationsPatch
import app.kusabi.patches.line.screen.hideHomeBirthdaysPatch
import app.kusabi.patches.line.screen.legacyHomePatch
import app.kusabi.patches.line.screen.hideRecommendedAccountsPatch
import app.kusabi.patches.line.screen.hideSearchPromotionsPatch
import app.kusabi.patches.line.screen.hideWalletTabPatch
import app.morphe.patcher.Patcher
import app.morphe.patcher.PatcherConfig
import app.morphe.patcher.patch.Patch
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue

/**
 * Applies the patches to a real LINE base.apk, which cannot be part of this repository:
 * `./gradlew :patches:test -PlineApk=<base.apk>`.
 */
class ApplyPatchesTest {
    @Test
    fun `all patches apply together`() = applyPatches(
        hideChatListAdsPatch,
        hideHomeAdsPatch,
        hideChatRoomAdsPatch,
        hideAlbumAdsPatch,
        hideNoteAdsPatch,
        hideOpenChatAdsPatch,
        hideWalletAdsPatch,
        hidePremiumPromotionsPatch,
        hideNewsTabPatch,
        hideWalletTabPatch,
        hideShoppingTabPatch,
        hideMiniAppTabPatch,
        hideTabLabelsPatch,
        hideHomeServicesPatch,
        hideHomeRecommendationsPatch,
        hideHomeBirthdaysPatch,
        legacyHomePatch,
        hideRecommendedAccountsPatch,
        hideSearchPromotionsPatch,
        hideAiButtonsPatch,
        hideAiTalkSuggestionsPatch,
        openLinksInBrowserPatch,
        removeLinkTrackingPatch,
        stopUsageTrackingPatch,
        readWithoutReceiptsPatch,
        keepUnsentMessagesPatch,
        useMicroGPatch,
    )

    @Test
    fun `HIDE_CHAT_LIST_ADS`() = applyPatches(hideChatListAdsPatch)

    @Test
    fun `HIDE_HOME_ADS`() = applyPatches(hideHomeAdsPatch)

    @Test
    fun `HIDE_CHAT_ROOM_ADS`() = applyPatches(hideChatRoomAdsPatch)

    @Test
    fun `HIDE_ALBUM_ADS`() = applyPatches(hideAlbumAdsPatch)

    @Test
    fun `HIDE_NOTE_ADS`() = applyPatches(hideNoteAdsPatch)

    @Test
    fun `HIDE_OPENCHAT_ADS`() = applyPatches(hideOpenChatAdsPatch)

    @Test
    fun `HIDE_WALLET_ADS`() = applyPatches(hideWalletAdsPatch)

    @Test
    fun `HIDE_PREMIUM_PROMOTIONS`() = applyPatches(hidePremiumPromotionsPatch)

    @Test
    fun `HIDE_NEWS_TAB`() = applyPatches(hideNewsTabPatch)

    @Test
    fun `HIDE_WALLET_TAB`() = applyPatches(hideWalletTabPatch)

    @Test
    fun `HIDE_SHOPPING_TAB`() = applyPatches(hideShoppingTabPatch)

    @Test
    fun `HIDE_MINI_APP_TAB`() = applyPatches(hideMiniAppTabPatch)

    @Test
    fun `HIDE_TAB_LABELS`() = applyPatches(hideTabLabelsPatch)

    @Test
    fun `HIDE_HOME_SERVICES`() = applyPatches(hideHomeServicesPatch)

    @Test
    fun `HIDE_HOME_RECOMMENDATIONS`() = applyPatches(hideHomeRecommendationsPatch)

    @Test
    fun `HIDE_HOME_BIRTHDAYS`() = applyPatches(hideHomeBirthdaysPatch)

    @Test
    fun `LEGACY_HOME`() = applyPatches(legacyHomePatch)

    @Test
    fun `HIDE_RECOMMENDED_ACCOUNTS`() = applyPatches(hideRecommendedAccountsPatch)

    @Test
    fun `HIDE_SEARCH_PROMOTIONS`() = applyPatches(hideSearchPromotionsPatch)

    @Test
    fun `HIDE_AI_BUTTONS`() = applyPatches(hideAiButtonsPatch)

    @Test
    fun `HIDE_AI_TALK_SUGGESTIONS`() = applyPatches(hideAiTalkSuggestionsPatch)

    @Test
    fun `OPEN_LINKS_IN_BROWSER`() = applyPatches(openLinksInBrowserPatch)

    @Test
    fun `REMOVE_LINK_TRACKING`() = applyPatches(removeLinkTrackingPatch)

    @Test
    fun `STOP_USAGE_TRACKING`() = applyPatches(stopUsageTrackingPatch)

    @Test
    fun `READ_WITHOUT_RECEIPTS`() = applyPatches(readWithoutReceiptsPatch)

    @Test
    fun `KEEP_UNSENT_MESSAGES`() = applyPatches(keepUnsentMessagesPatch)

    @Test
    fun `USE_MICROG`() = applyPatches(useMicroGPatch)

    private fun applyPatches(vararg patches: Patch) {
        val path = System.getProperty("lineApk")
        assumeTrue("No -PlineApk", path != null)
        val apk = File(path!!)
        val directory = createTempDirectory("kusabi-patches-").toFile()
        try {
            val output = directory.resolve("patched-unsigned.apk")

            // Validation fails if a fingerprint matches more than one method.
            val config = PatcherConfig(
                apk, directory.resolve("patcher-tmp"), targetPatcherVersion = "2.0.0", validate = true,
            )
            Patcher(config).use { patcher ->
                patcher += patches.toSet()
                runBlocking { patcher().collect { result -> result.exception?.let { throw it } } }
                patcher.writeApk(output)
            }
            assertTrue(output.length() > 0)
        } finally {
            directory.deleteRecursively()
        }
    }
}
