package app.kusabi.patches.line.screen

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.kusabi.patches.line.addStaticHelper
import app.kusabi.patches.line.calls
import app.kusabi.patches.line.code
import app.kusabi.patches.line.reference
import app.kusabi.patches.line.requireSingle
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val LABEL = "Ljp/naver/line/android/activity/main/bottomnavigationbar/BottomNavigationBarTextView;"
private const val HIDE_LABEL = "kusabiHideTabLabel"

/** Finds the constructors that bind the tab button's text view. */
private object TabLabelBindings : Fingerprint(
    name = "<init>",
    returnType = "V",
    custom = { method, _ ->
        method.parameterTypes.firstOrNull() == "Landroid/view/ViewGroup;" &&
            method.code.any { it.opcode == Opcode.CHECK_CAST && it.reference<TypeReference>()?.type == LABEL }
    },
)

val hideTabLabelsPatch = patch(
    name = "Hide tab labels",
    description = "Hides the text under the bottom tab icons.",
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
        val bindings = TabLabelBindings.matchAll()
        if (bindings.size != 2) throw PatchException("Expected both tab label bindings")
        mutableClassDefBy(LABEL).addStaticHelper(
            HIDE_LABEL, listOf(LABEL), "V", 2,
            """
                const/16 v0, 0x8
                invoke-virtual {p0, v0}, Landroid/view/View;->setVisibility(I)V
                return-void
            """.trimIndent(),
            visibility = AccessFlags.PUBLIC,
        )
        for (binding in bindings) {
            val method = binding.method
            val code = method.code
            val cast = code.indices.requireSingle("tab label cast") {
                code[it].opcode == Opcode.CHECK_CAST && code[it].reference<TypeReference>()?.type == LABEL
            }
            val lookup = code.getOrNull(cast - 3)
            val result = code.getOrNull(cast - 2)
            val register = (code[cast] as OneRegisterInstruction).registerA
            if (lookup?.calls("Landroid/view/View;", "findViewById", listOf("I"), "Landroid/view/View;") != true ||
                result?.opcode != Opcode.MOVE_RESULT_OBJECT || (result as OneRegisterInstruction).registerA != register
            ) throw PatchException("Missing tab label lookup")
            method.addInstructions(cast + 1, "invoke-static/range {v$register .. v$register}, $LABEL->$HIDE_LABEL($LABEL)V")
        }
    }
}
