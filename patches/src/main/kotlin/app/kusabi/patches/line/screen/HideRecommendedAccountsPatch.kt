package app.kusabi.patches.line.screen

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.kusabi.patches.line.configParser
import app.kusabi.patches.line.zeroConfigValue
import app.morphe.patcher.patch.patch

private const val RECOMMENDED_ACCOUNTS = "function.chattab.friendsubtab.oa.recommend"
private val friendListConfig = configParser(RECOMMENDED_ACCOUNTS)

val hideRecommendedAccountsPatch = patch(
    name = "Hide recommended accounts",
    description = "Hides recommended Official Accounts in the chat tab's friends list.",
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute { friendListConfig.method.zeroConfigValue(RECOMMENDED_ACCOUNTS, "I") }
}
