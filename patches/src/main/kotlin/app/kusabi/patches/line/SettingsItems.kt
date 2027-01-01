package app.kusabi.patches.line

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.PatchException
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

/** Builds the list of items on the main settings screen. */
private object MainSettingsItems : Fingerprint(
    name = "<clinit>",
    returnType = "V",
    parameters = emptyList(),
    filters = listOf(
        fieldAccess(name = "MyLypPremium", opcode = Opcode.SGET_OBJECT),
        fieldAccess(name = "AiSubscription", opcode = Opcode.SGET_OBJECT),
    ),
)

/** Decides whether one settings item is shown. */
private fun itemVisibility(type: String) = Fingerprint(
    name = "invokeSuspend",
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Ljava/lang/Object;"),
    custom = { method, owner ->
        owner.type == type && method.code.any { it.calls("Ljava/lang/Boolean;", "valueOf", listOf("Z"), "Ljava/lang/Boolean;") }
    },
)

/** Hides the first [count] items that LINE builds with the given id. */
internal fun hideSettingsItems(id: String, count: Int = 1) {
    val code = MainSettingsItems.originalMethod.code
    val idIndex = code.indices.requireSingle("settings id $id") {
        code[it].opcode == Opcode.SGET_OBJECT && code[it].reference<FieldReference>()?.name == id
    }
    val constructors = (idIndex until code.size).filter { index ->
        code[index].reference<MethodReference>()?.let {
            it.name == "<init>" && it.parameterTypes.size > 10 && it.parameterTypes.first() == "Ljava/lang/String;"
        } == true
    }.take(count)
    if (constructors.size != count) throw PatchException("Missing settings item $id")

    constructors.forEach { constructor ->
        // The visibility check is the last object created for an item.
        val visibility = code.take(constructor).last { it.opcode == Opcode.NEW_INSTANCE }.reference<TypeReference>()!!.type
        itemVisibility(visibility).method.addInstructions(
            0,
            """
                sget-object p0, Ljava/lang/Boolean;->FALSE:Ljava/lang/Boolean;
                return-object p0
            """.trimIndent(),
        )
    }
}
