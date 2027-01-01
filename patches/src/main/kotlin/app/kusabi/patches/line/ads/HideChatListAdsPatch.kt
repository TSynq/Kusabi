package app.kusabi.patches.line.ads

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.returnEarly

@Suppress("unused")
val hideChatListAdsPatch = patch(
    name = "Hide chat list ads",
    description = "Hides the banner above the chat list and the ads in the friend list next to it. LINE also uses the banner for its own notices, such as birthdays.",
) {
    compatibleWith(COMPATIBILITY_LINE)

    execute {
        // Both views stay hidden until this code shows them, so no empty space is left.
        ResumeSmartChannelFingerprint.method.returnEarly()

        // The caller ignores the result, it only checks that the coroutine is not suspended.
        ShowGoogleAdFingerprint.method.returnEarly(null)

        hideFeedAds("GCS_CHAT_FRIEND")
    }
}
