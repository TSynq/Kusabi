package app.kusabi.patches.line.privacy

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.kusabi.patches.line.code
import app.kusabi.patches.line.reference
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.returnEarly
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val SEND_CHAT_CHECKED = "sendChatChecked"

private object SendChatChecked : Fingerprint(
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Lorg/apache/thrift/n;"),
    strings = listOf(SEND_CHAT_CHECKED),
    custom = { method, _ ->
        method.code.any { it.reference<StringReference>()?.string == SEND_CHAT_CHECKED }
    },
)

val readWithoutReceiptsPatch = patch(
    name = "Read without read receipts",
    description = "Stops sending read receipts in regular chats. OpenChat is unaffected.",
    default = false,
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
        // A null result tells LINE the receipt was sent successfully.
        SendChatChecked.matchAll(1..1).single().method.returnEarly(null)
    }
}
