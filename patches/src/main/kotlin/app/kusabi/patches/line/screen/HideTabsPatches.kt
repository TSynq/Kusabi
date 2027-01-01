package app.kusabi.patches.line.screen

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.kusabi.patches.line.addStaticHelper
import app.kusabi.patches.line.calls
import app.kusabi.patches.line.code
import app.kusabi.patches.line.reference
import app.kusabi.patches.line.requireSingle
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

/** Builds the active bottom-navigation tabs for the account and region. */
private object ActiveTabs : Fingerprint(
    returnType = "Ljava/util/List;",
    parameters = emptyList(),
    filters = listOf(
        fieldAccess(name = "LIMITED_NETWORK", opcode = Opcode.SGET_OBJECT),
        fieldAccess(name = "COMMERCE", opcode = Opcode.SGET_OBJECT),
        fieldAccess(name = "MINI", opcode = Opcode.SGET_OBJECT),
    ),
)

private const val CONTEXT = "Landroid/content/Context;"
private const val LAUNCH_FALLBACK = "kusabiNormalizeLaunchTab"

/** Resolves explicit, configured, and stored launch tabs, with an active-list default. */
private object LaunchTab : Fingerprint(
    isStatic = true,
    returnType = "L",
    parameters = listOf(CONTEXT, "Landroid/content/Intent;"),
    strings = listOf("TAB_ID"),
    filters = listOf(fieldAccess(name = "APP_MAIN_TAB_ID", opcode = Opcode.SGET_OBJECT)),
)

private val launchFallback = patch {
    execute {
        val method = LaunchTab.method
        val code = method.code
        val enumType = method.returnType
        val repositoryType = ActiveTabs.originalMethod.definingClass
        val lookup = code.requireSingle("launch tab repository lookup") {
            it.opcode == Opcode.INVOKE_STATIC && it.reference<MethodReference>()?.let { ref ->
                ref.parameterTypes.size == 2 && ref.parameterTypes[0] == CONTEXT && ref.returnType == "Ljava/lang/Object;"
            } == true
        }
        val lookupCall = lookup as FiveRegisterInstruction
        val lookupRef = lookup.reference<MethodReference>()
        val repositoryLoad = code.requireSingle("launch tab repository key") {
            it.opcode == Opcode.SGET_OBJECT && it.reference<FieldReference>()?.definingClass == repositoryType
        }
        val key = repositoryLoad.reference<FieldReference>()
        val listGetter = code.requireSingle("active tab list getter") {
            it.reference<MethodReference>()?.let { ref ->
                ref.definingClass == repositoryType && ref.parameterTypes.isEmpty() && ref.returnType == "Ljava/util/List;"
            } == true
        }.reference<MethodReference>()
        val repositoryIndex = code.indexOf(repositoryLoad)
        val contextRegister = lookupCall.registerC
        val keyRegister = (repositoryLoad as OneRegisterInstruction).registerA
        val returns = code.indices.filter { code[it].opcode == Opcode.RETURN_OBJECT }
        val repositoryCast = code.requireSingle("launch tab repository cast") {
            it.opcode == Opcode.CHECK_CAST && it.reference<TypeReference>()?.type == repositoryType
        }
        if (returns.size != 4 || returns[1] >= repositoryIndex || returns[2] <= code.indexOf(repositoryCast) ||
            keyRegister != lookupCall.registerD
        ) throw PatchException("Unexpected launch tab resolver")
        val storedRegister = (code[returns.last()] as OneRegisterInstruction).registerA

        LaunchTab.classDef.addStaticHelper(
            LAUNCH_FALLBACK, listOf(CONTEXT, enumType), enumType, 4,
            """
                return-object p1
                sget-object v0, $key
                invoke-static {p0, v0}, $lookupRef
                move-result-object v0
                check-cast v0, $repositoryType
                invoke-virtual {v0}, $listGetter
                move-result-object v0
                const/4 v1, 0x0
                invoke-interface {v0, v1}, Ljava/util/List;->get(I)Ljava/lang/Object;
                move-result-object v0
                check-cast v0, $enumType
                return-object v0
            """.trimIndent(),
        )
        val helper = "${method.definingClass}->$LAUNCH_FALLBACK($CONTEXT$enumType)$enumType"
        // This join still has the original context, before the resolver reuses its register.
        method.replaceInstruction(repositoryIndex, "invoke-static {v$contextRegister, v$storedRegister}, $helper")
        method.addInstructions(repositoryIndex + 1, """
            move-result-object v$storedRegister
            sget-object v$keyRegister, $key
        """.trimIndent())
        for (index in returns.take(2).asReversed()) {
            val candidate = (code[index] as OneRegisterInstruction).registerA
            method.addInstructions(index, """
                invoke-static {v$contextRegister, v$candidate}, $helper
                move-result-object v$candidate
            """.trimIndent())
        }
    }
}

private fun hideTabs(name: String, description: String, vararg entries: String) = patch(
    name = name,
    description = description,
) {
    compatibleWith(COMPATIBILITY_LINE)
    dependsOn(launchFallback)
    execute {
        val method = ActiveTabs.method
        val enumType = LaunchTab.originalMethod.returnType
        val fallback = LaunchTab.classDef.methods.requireSingle("launch tab fallback helper") { it.name == LAUNCH_FALLBACK }
        for (entry in entries) {
            val code = method.code
            val load = code.requireSingle("load of the $entry tab") {
                it.opcode == Opcode.SGET_OBJECT && it.reference<FieldReference>()?.let { field ->
                    field.definingClass == enumType && field.type == enumType && field.name == entry
                } == true
            } as OneRegisterInstruction
            val addIndex = code.indexOf(load) + 1
            val add = code.getOrNull(addIndex) as? FiveRegisterInstruction
            if (add == null || add.opcode != Opcode.INVOKE_VIRTUAL || add.registerD != load.registerA ||
                !add.calls("Ljava/util/ArrayList;", "add", listOf("Ljava/lang/Object;"), "Z") ||
                code.getOrNull(addIndex + 1)?.opcode == Opcode.MOVE_RESULT
            ) throw PatchException("Missing unused ArrayList.add for the $entry tab")
            method.replaceInstruction(addIndex, "nop")
            method.addInstructions(addIndex + 1, "nop\nnop")

            val fallbackStart = fallback.code.requireSingle("fallback repository lookup") {
                it.opcode == Opcode.SGET_OBJECT && it.reference<FieldReference>()?.definingClass == method.definingClass
            }
            fallback.addInstructions(
                0,
                """
                    sget-object v0, ${load.reference<FieldReference>()}
                    if-eq p1, v0, :fallback
                """.trimIndent(),
                ExternalLabel("fallback", fallbackStart),
            )
        }
    }
}

val hideNewsTabPatch = hideTabs("Hide News tab", "Removes the News tab from the bottom bar.", "NEWS", "NEWS_ROW")
val hideWalletTabPatch = hideTabs("Hide Wallet tab", "Removes the Wallet tab from the bottom bar.", "WALLET")
val hideShoppingTabPatch = hideTabs("Hide Shopping tab", "Removes the Shopping tab from the bottom bar.", "COMMERCE", "COMMERCE_TW")
val hideMiniAppTabPatch = hideTabs("Hide Mini app tab", "Removes the Mini app tab from the bottom bar.", "MINI")
