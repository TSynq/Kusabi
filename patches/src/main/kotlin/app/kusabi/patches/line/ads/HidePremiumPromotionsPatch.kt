package app.kusabi.patches.line.ads

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.kusabi.patches.line.calls
import app.kusabi.patches.line.code
import app.kusabi.patches.line.configParser
import app.kusabi.patches.line.hideSettingsItems
import app.kusabi.patches.line.reference
import app.kusabi.patches.line.requireSingle
import app.kusabi.patches.line.zeroConfigValue
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.returnEarly
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private const val STICKER_SHOP = "function.stickershop.settings.enablelyppromotion"
private const val PICKER_CHIP = "function.album.premium.picker_floating_chip"

/** Describes the switch for the Premium popups that LINE's servers can open at any time. */
private object PremiumPopupToString : Fingerprint(
    name = "toString",
    returnType = "Ljava/lang/String;",
    parameters = emptyList(),
    strings = listOf("CmsPopupConfiguration(isCmsPopupEnabled="),
)

/** Loads the Premium section on Home. Null is LINE's own answer when there is nothing to show. */
private object HomePremiumSection : Fingerprint(
    name = "invokeSuspend",
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Ljava/lang/Object;"),
    custom = { _, owner ->
        owner.type.startsWith("Lcom/linecorp/line/home/ui/impl/lyprecommendation/LypRecommendationViewModel\$")
    },
)

/** Reads the sticker shop's promotion switch. */
private val stickerShopConfig = configParser(STICKER_SHOP)

/** Reads whether the album promotion tooltip has already been shown. */
private object AlbumTooltipSeen : Fingerprint(
    returnType = "Z",
    parameters = emptyList(),
    filters = listOf(fieldAccess(name = "ALBUM_LYP_PROMOTION_TOOLTIP_SHOWN_V2", opcode = Opcode.SGET_OBJECT)),
)

/** Reads the album picker's promotion switch. */
private val albumPromotionConfig = configParser(PICKER_CHIP, "function.album.premium.lyp.chat_entry_policy")

/** Chooses an album or backup banner in the chat media viewer. */
private object MediaViewerPromotion : Fingerprint(
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Ljava/util/List;", "L", "Z"),
    custom = { method, owner ->
        owner.type.startsWith("Ljp/naver/gallery/viewer/") &&
            method.code.any { it.calls("Ljava/util/Collection;", "add", listOf("Ljava/lang/Object;"), "Z") } &&
            method.code.any { it.reference<FieldReference>()?.type?.startsWith("Ljp/naver/gallery/viewer/") == true }
    },
)

val hidePremiumPromotionsPatch = patch(
    name = "Hide Premium promotions",
    description = "Hides the automatic Premium popups, the Premium section on Home, the Premium item in the settings, the sticker shop promotion, the album tooltip, picker chip, and album and backup banners in the chat media viewer.",
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
        PremiumPopupToString.classDef.methods.requireSingle("Premium popup switch") {
            it.returnType == "Z" && it.parameterTypes.isEmpty()
        }.returnEarly(false)
        HomePremiumSection.method.returnEarly(null)
        hideSettingsItems("MyLypPremium")
        stickerShopConfig.method.zeroConfigValue(STICKER_SHOP)
        AlbumTooltipSeen.method.returnEarly(true)
        albumPromotionConfig.method.zeroConfigValue(PICKER_CHIP)
        MediaViewerPromotion.method.returnEarly(null)
    }
}
