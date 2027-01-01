package app.kusabi.patches.line.privacy

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.kusabi.patches.line.branchTargetIndex
import app.kusabi.patches.line.code
import app.kusabi.patches.line.isGoto
import app.kusabi.patches.line.reference
import app.kusabi.patches.line.requireSingle
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.returnEarly
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val NOTIFICATION_SERVICE = "Ljp/naver/line/android/access/remote/LineAccessServiceForNotification"
private const val SQUARE_CHAT = "Lcom/linecorp/square/chat/"

private fun Method.isChatVisibilityCallback() =
    AccessFlags.PUBLIC.isSet(accessFlags) && !AccessFlags.STATIC.isSet(accessFlags) &&
        returnType == "V" && parameterTypes.singleOrNull()?.startsWith("L") == true

private object UnreadMessageFound : Fingerprint(
    name = "onUnreadMessageFound",
    returnType = "V",
    parameters = listOf("L"),
    isStatic = false,
    custom = { method, owner ->
        method.isChatVisibilityCallback() && owner.methods.any {
            it.name == "onLockScreenVisibilityChanged" && it.isChatVisibilityCallback()
        }
    },
)

private fun Instruction.isForegroundCall() = opcode == Opcode.INVOKE_INTERFACE &&
    reference<MethodReference>()?.let {
        it.name == "isForeground" && it.parameterTypes.isEmpty() && it.returnType == "Z"
    } == true

private object ReadOnSend : Fingerprint(
    returnType = "Ljava/lang/Object;",
    parameters = listOf("I", "Lkotlin/coroutines/Continuation;"),
    isStatic = false,
    strings = listOf("blocked."),
    custom = { method, _ ->
        val code = method.code
        code.any { it.reference<StringReference>()?.string == "blocked." } &&
            code.any { it.isForegroundCall() }
    },
)

private fun Instruction.isSquareChatCategoryCall() =
    (opcode == Opcode.INVOKE_STATIC || opcode == Opcode.INVOKE_STATIC_RANGE) &&
        reference<MethodReference>()?.let {
            it.definingClass == "${SQUARE_CHAT}SquareChatUtils;" &&
                it.parameterTypes == listOf("Ljava/lang/String;") &&
                it.returnType == "${SQUARE_CHAT}SquareChatCategory;"
        } == true

private object ReadOnNotificationReply : Fingerprint(
    returnType = "V",
    parameters = emptyList(),
    isStatic = false,
    custom = { method, owner ->
        owner.type.startsWith("${NOTIFICATION_SERVICE}\$") &&
            AccessFlags.PUBLIC.isSet(method.accessFlags) && AccessFlags.FINAL.isSet(method.accessFlags) &&
            method.code.any { it.isSquareChatCategoryCall() }
    },
)

private fun MutableMethod.skipReadOnSend() {
    val code = code
    val call = code.indices.requireSingle("isForeground call on send") { code[it].isForegroundCall() }
    val result = code.getOrNull(call + 1) as? OneRegisterInstruction
    val branch = code.getOrNull(call + 2) as? OneRegisterInstruction
    if (result?.opcode != Opcode.MOVE_RESULT || branch?.opcode != Opcode.IF_EQZ ||
        branch.registerA != result.registerA
    ) throw PatchException("Missing isForeground branch on send")

    replaceInstruction(call + 1, "const/16 v${result.registerA}, 0x0")
}

internal fun MutableMethod.skipReadOnNotificationReply() {
    val code = code
    val category = code.indices.requireSingle("SquareChatUtils category call") { code[it].isSquareChatCategoryCall() }
    val result = code.getOrNull(category + 1) as? OneRegisterInstruction
    val branch = (category + 1 until code.size).firstOrNull { code[it].opcode == Opcode.IF_EQZ }
        ?: throw PatchException("Missing notification reply category branch")
    val jump = code.indices.requireSingle("notification reply goto") { code[it].isGoto() }
    val regularChat = code[branch].branchTargetIndex()
    val removeNotification = code[jump].branchTargetIndex()
    val cleanup = code.getOrNull(removeNotification)
    if (result?.opcode != Opcode.MOVE_RESULT_OBJECT ||
        (code[branch] as OneRegisterInstruction).registerA != result.registerA ||
        jump <= branch || regularChat <= jump || removeNotification <= regularChat || cleanup == null
    ) throw PatchException("Unexpected notification reply read branches")

    addInstructions(branch, "goto/32 :remove_notification", ExternalLabel("remove_notification", cleanup))
}

val readWithoutReceiptsPatch = patch(
    name = "Read without read receipts",
    description = "Opening a chat does not send read receipts or clear its unread count. Marking a chat as read by hand still sends read receipts.",
    default = false,
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
        val callbacks = UnreadMessageFound.matchAll(2..2)
        if (callbacks.map { it.originalClassDef.type }.distinct().size != 2) {
            throw PatchException("Expected two chat visibility callback classes")
        }
        callbacks.forEach { callback ->
            callback.originalClassDef.methods.requireSingle("lock screen visibility callback") {
                it.name == "onLockScreenVisibilityChanged" && it.isChatVisibilityCallback()
            }
            callback.method.returnEarly()
        }
        ReadOnSend.matchAll(1..1).single().method.skipReadOnSend()
        ReadOnNotificationReply.matchAll(1..1).single().method.skipReadOnNotificationReply()
    }
}
