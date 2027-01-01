package app.kusabi.patches.line.screen

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.kusabi.patches.line.configParser
import app.kusabi.patches.line.zeroConfigValue
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.returnEarly
import com.android.tools.smali.dexlib2.Opcode

private const val ROLLING_KEYWORDS = "function.search.portal_search_rolling_keyword.enabled"
private val searchConfig = configParser(ROLLING_KEYWORDS)

private object YahooSearchBar : Fingerprint(
    isStatic = false,
    returnType = "Z",
    parameters = emptyList(),
    filters = listOf("NEWS", "YAHOO_1", "YAHOO_2", "YAHOO_3").map {
        fieldAccess(name = it, opcode = Opcode.SGET_OBJECT)
    },
)

val hideSearchPromotionsPatch = patch(
    name = "Hide search bar promotions",
    description = "Removes Yahoo! branding and rotating search terms from the News search bar.",
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
        searchConfig.method.zeroConfigValue(ROLLING_KEYWORDS)
        YahooSearchBar.method.returnEarly(false)
    }
}
