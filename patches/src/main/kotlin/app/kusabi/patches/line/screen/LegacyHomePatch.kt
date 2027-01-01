package app.kusabi.patches.line.screen

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.kusabi.patches.line.configParser
import app.kusabi.patches.line.zeroConfigValue
import app.morphe.patcher.patch.patch

private const val LINE_HOME = "function.maintab.line_home"
private const val LINE_HOME_GLOBAL = "function.maintab.line_home_global"
private val homeConfig = configParser(LINE_HOME, LINE_HOME_GLOBAL)

val legacyHomePatch = patch(
    name = "Legacy Home",
    description = "Uses the older Home screen.",
    default = false,
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
        homeConfig.method.apply {
            zeroConfigValue(LINE_HOME)
            zeroConfigValue(LINE_HOME_GLOBAL)
        }
    }
}
