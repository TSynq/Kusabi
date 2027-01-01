package app.kusabi.patches.line.ads

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import com.android.tools.smali.dexlib2.Opcode

/**
 * SmartChannelViewController.onLessorResume: starts observing the state of the banner above the chat list.
 * The string is the name of a Kotlin function reference, which is not obfuscated.
 */
internal object ResumeSmartChannelFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(),
    strings = listOf("dismissShowingDialog()V"),
)

/**
 * ChatTabGoogleAdController: runs each time the Google ad above the chat list should be shown or hidden.
 * The names of enum entries are not obfuscated.
 */
internal object ShowGoogleAdFingerprint : Fingerprint(
    name = "invokeSuspend",
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Ljava/lang/Object;"),
    filters = listOf(fieldAccess(name = "GOOGLE_AD", opcode = Opcode.SGET_OBJECT)),
)
