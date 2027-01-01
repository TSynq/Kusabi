package app.kusabi.patches.line.screen

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.kusabi.patches.line.calls
import app.kusabi.patches.line.code
import app.kusabi.patches.line.configParser
import app.kusabi.patches.line.hideSettingsItems
import app.kusabi.patches.line.keyIndex
import app.kusabi.patches.line.reference
import app.kusabi.patches.line.requireSingle
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.returnEarly
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/** Binds the shared search-bar slot for the AI and AI Pet icons. */
private object AiEntryBinding : Fingerprint(
    returnType = "V",
    parameters = emptyList(),
    filters = listOf(fieldAccess(name = "HIDDEN", opcode = Opcode.SGET_OBJECT)),
    custom = { method, _ ->
        val code = method.code
        val entries = code.filter { it.opcode == Opcode.SGET_OBJECT }.mapNotNull { it.reference<FieldReference>() }
        entries.any { hidden -> hidden.name == "HIDDEN" && entries.any { it.name == "PET" && it.definingClass == hidden.definingClass } } &&
            code.any { it.calls("Landroid/view/View;", "findViewById", listOf("I"), "Landroid/view/View;") } &&
            code.any { it.calls("Landroidx/constraintlayout/widget/Guideline;", "setGuidelineEnd", listOf("I"), "V") }
    },
)

private const val AI_SUGGESTIONS = "function.ai.talk.suggestions.enabled"
private const val AGENT_I = "function.ai.agenti.enabled"
private const val HOME_VIEW_MODEL = "Lcom/linecorp/line/home26/impl/viewmodel/Home26ViewModel;"

private fun Method.defaultBooleanGetter(key: String): MethodReference {
    val code = code
    return code.getOrNull(code.keyIndex(key) + 1)
        ?.takeIf { it.opcode == Opcode.INVOKE_VIRTUAL }
        ?.reference<MethodReference>()
        ?.takeIf { it.parameterTypes.isEmpty() && it.returnType == "Z" }
        ?: throw PatchException("Missing default getter for $key")
}

private fun agentISupport(getter: MethodReference) = Fingerprint(
    isStatic = true,
    returnType = "Z",
    parameters = listOf("L"),
    custom = { method, _ ->
        method.code.mapNotNull { it.reference<MethodReference>() }.singleOrNull {
            it.parameterTypes.isEmpty() && it.returnType == "Z"
        } == getter
    },
)

private fun homeHeader(helper: MethodReference) = Fingerprint(
    isStatic = true,
    returnType = "V",
    parameters = listOf("L", "L", "I"),
    custom = { method, _ ->
        method.code.any { it.opcode.setsRegister() && it.reference<FieldReference>()?.definingClass == HOME_VIEW_MODEL } &&
            method.code.any { it.opcode == Opcode.INVOKE_STATIC && it.reference<MethodReference>() == helper }
    },
)

/** Checks both enablement paths before setting up suggestions for a conversation type. */
private fun talkSuggestionSupport(getter: MethodReference) = Fingerprint(
    returnType = "Z",
    parameters = listOf("L", "Z"),
    custom = { method, _ ->
        method.code.any { it.reference<MethodReference>() == getter } &&
            method.code.any { it.calls("Ljava/lang/Enum;", "ordinal", emptyList(), "I") }
    },
)

val hideAiButtonsPatch = patch(
    name = "Hide AI buttons",
    description = "Hides the AI and AI Pet buttons next to the main search bar, the Agent i icon in the Home header, and the Agent i items in the settings.",
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
        val getter = configParser(AGENT_I).matchAll(1..1).single().originalMethod.defaultBooleanGetter(AGENT_I)
        val helper = agentISupport(getter).matchAll(1..1).single().originalMethod
        val header = homeHeader(helper).matchAll(1..1).single().method
        val code = header.code
        val callIndex = code.indices.requireSingle("Agent i support call in Home header") {
            code[it].opcode == Opcode.INVOKE_STATIC && code[it].reference<MethodReference>() == helper
        }
        val result = code.getOrNull(callIndex + 1)
        if (result?.opcode != Opcode.MOVE_RESULT || result !is OneRegisterInstruction) {
            throw PatchException("Missing Agent i support result in Home header")
        }
        header.replaceInstruction(callIndex + 1, "const/16 v${result.registerA}, 0x0")

        AiEntryBinding.method.returnEarly()
        // LINE has two items with this id, and shows the one that fits the account.
        hideSettingsItems("AiSubscription", count = 2)
    }
}

val hideAiTalkSuggestionsPatch = patch(
    name = "Hide AI talk suggestions",
    description = "Hides the AI suggestions panel and chips in conversations.",
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
        val parser = configParser(AI_SUGGESTIONS).matchAll(1..1).single().originalMethod
        val getter = parser.defaultBooleanGetter(AI_SUGGESTIONS)
        talkSuggestionSupport(getter).method.returnEarly(false)
    }
}
