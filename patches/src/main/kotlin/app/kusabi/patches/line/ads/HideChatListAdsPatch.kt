package app.kusabi.patches.line.ads

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.returnEarly

@Suppress("unused")
val hideChatListAdsPatch = patch(
    name = "Hide chat list ads",
    description = "Hides the banner above the chat list. LINE also uses it for its own notices, such as birthdays.",
) {
    compatibleWith(COMPATIBILITY_LINE)

    execute {
        // Both views stay hidden until this code shows them, so no empty space is left.
        ResumeSmartChannelFingerprint.method.returnEarly()

        // The caller ignores the result, it only checks that the coroutine is not suspended.
        ShowGoogleAdFingerprint.method.returnEarly(null)
    }
}
