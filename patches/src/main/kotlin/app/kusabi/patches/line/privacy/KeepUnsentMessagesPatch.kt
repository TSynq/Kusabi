package app.kusabi.patches.line.privacy

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.kusabi.patches.line.calls
import app.kusabi.patches.line.code
import app.kusabi.patches.line.reference
import app.kusabi.patches.line.requireSingle
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val NOTIFIED_DESTROY_MESSAGE = "NOTIFIED_DESTROY_MESSAGE"

private fun Instruction.notifiedDestroyMessage(enumType: String): FieldReference? =
    takeIf { it.opcode == Opcode.SGET_OBJECT }?.reference<FieldReference>()?.takeIf {
        it.name == NOTIFIED_DESTROY_MESSAGE && it.definingClass == enumType && it.type == enumType
    }

private object UnsendProcessorConstructor : Fingerprint(
    name = "<init>",
    returnType = "V",
    parameters = listOf("L", "L", "I"),
    filters = listOf(fieldAccess(name = NOTIFIED_DESTROY_MESSAGE, opcode = Opcode.SGET_OBJECT)),
    custom = { method, owner ->
        val enumType = method.parameterTypes[1].toString()
        val superclass = owner.superclass
        val code = method.code
        val operationIndex = code.indexOfFirst { it.notifiedDestroyMessage(enumType) != null }
        superclass != null && operationIndex >= 0 && code.drop(operationIndex + 1).count {
            it.opcode == Opcode.INVOKE_DIRECT && it.calls(superclass, "<init>", listOf(enumType), "V")
        } == 1
    },
)

/** The processor ends by creating its success result and returning it. Switch tables follow that return. */
private fun Method.successConstructor(): MethodReference? {
    val (creation, result) = code.dropLastWhile { it.opcode != Opcode.RETURN_OBJECT }.takeLast(2)
        .takeIf { it.size == 2 } ?: return null
    val constructor = creation.takeIf { it.opcode == Opcode.INVOKE_DIRECT }?.reference<MethodReference>() ?: return null
    return constructor.takeIf {
        it.name == "<init>" && it.parameterTypes == listOf("Z") &&
            (creation as FiveRegisterInstruction).registerC == (result as OneRegisterInstruction).registerA
    }
}

private object ProcessUnsend : Fingerprint(
    isStatic = false,
    returnType = "Ljava/lang/Object;",
    parameters = listOf("L", "L", "Lkotlin/coroutines/Continuation;"),
    custom = { method, _ -> method.successConstructor() != null },
)

val keepUnsentMessagesPatch = patch(
    name = "Keep unsent messages",
    description = "Keeps messages that other people unsend in regular chats. OpenChat is unaffected.",
    default = false,
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
        val constructor = UnsendProcessorConstructor.matchAll(1..1).single()
        val owner = constructor.originalClassDef
        val enumType = constructor.originalMethod.parameterTypes[1].toString()
        val notified = constructor.originalMethod.code.mapNotNull { it.notifiedDestroyMessage(enumType) }
            .requireSingle("notified unsend operation load") { true }
        val superclass = owner.superclass ?: throw PatchException("Missing unsend processor superclass")
        val operation = classDefBy(superclass).instanceFields.requireSingle("unsend operation field") {
            it.type == enumType
        }

        val processor = ProcessUnsend.matchAll(owner, 1..1).single()
        val original = processor.originalMethod
        val locals = (original.implementation?.registerCount ?: 0) - original.parameterTypes.size - 1
        if (locals !in 2..15) throw PatchException("Unexpected register layout in unsend processor")
        val success = original.successConstructor() ?: throw PatchException("Missing unsend success result")
        processor.method.addInstructions(0, """
            iget-object v0, p0, $operation
            sget-object v1, $notified
            if-ne v0, v1, :process_unsend
            new-instance v0, ${success.definingClass}
            const/4 v1, 0x0
            invoke-direct {v0, v1}, $success
            return-object v0
            :process_unsend
            nop
        """.trimIndent())
    }
}
