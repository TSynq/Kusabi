package app.kusabi.patches.line.screen

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.kusabi.patches.line.calls
import app.kusabi.patches.line.code
import app.kusabi.patches.line.configParser
import app.kusabi.patches.line.hideSettingsItems
import app.kusabi.patches.line.keyIndex
import app.kusabi.patches.line.reference
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.returnEarly
import com.android.tools.smali.dexlib2.Opcode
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

/** Reads the main AI talk suggestions setting, next to its default getter. */
private val aiSuggestionConfig = configParser(AI_SUGGESTIONS)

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
    description = "Hides the AI and AI Pet buttons next to the main search bar, and the Agent i items in the settings.",
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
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
        val code = aiSuggestionConfig.originalMethod.code
        val getter = code.getOrNull(code.keyIndex(AI_SUGGESTIONS) + 1)
            ?.takeIf { it.opcode == Opcode.INVOKE_VIRTUAL }
            ?.reference<MethodReference>()
            ?.takeIf { it.parameterTypes.isEmpty() && it.returnType == "Z" }
            ?: throw PatchException("Missing AI talk suggestions getter")
        talkSuggestionSupport(getter).method.returnEarly(false)
    }
}
