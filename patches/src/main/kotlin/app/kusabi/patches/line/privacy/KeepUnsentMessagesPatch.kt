package app.kusabi.patches.line.privacy

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.kusabi.patches.line.branchTargetIndex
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
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11n
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod

private const val NOTIFIED_DESTROY_MESSAGE = "NOTIFIED_DESTROY_MESSAGE"
private const val IS_OTHERS_MESSAGE = "kusabiIsOthersMessage"
private const val STRING = "Ljava/lang/String;"
private const val OBJECT = "Ljava/lang/Object;"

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

private fun messageModel(text: String) = Fingerprint(
    name = "toString",
    returnType = STRING,
    parameters = emptyList(),
    strings = listOf(text),
    custom = { method, _ -> method.code.any { it.reference<StringReference>()?.string?.contains(text) == true } },
)

private fun Instruction.creates(type: String) =
    opcode == Opcode.NEW_INSTANCE && reference<TypeReference>()?.type == type

/** Regular chats have their own models with the same texts, so the transaction decides which ones are OpenChat's. */
private fun openChatTransaction(myMessages: List<String>, othersMessages: List<String>) = Fingerprint(
    name = "invoke",
    returnType = OBJECT,
    parameters = emptyList(),
    isStatic = false,
    custom = { method, _ ->
        AccessFlags.PUBLIC.isSet(method.accessFlags) && AccessFlags.FINAL.isSet(method.accessFlags) &&
            method.code.let { code ->
                listOf(myMessages, othersMessages).all { types -> types.any { type -> code.any { it.creates(type) } } }
            }
    },
)

private fun openChatUnsendCaller(transaction: String) = Fingerprint(
    name = "invokeSuspend",
    returnType = OBJECT,
    parameters = listOf(OBJECT),
    isStatic = false,
    custom = { method, _ -> method.code.any { it.creates(transaction) } },
)

internal fun Method.copyOpenChatSenderCheck(myMessage: String, othersMessage: String): MutableMethod {
    val code = code
    val delete = code.indexOfFirst {
        (it.opcode == Opcode.INVOKE_INTERFACE || it.opcode == Opcode.INVOKE_INTERFACE_RANGE) &&
            it.reference<MethodReference>()?.let { call ->
                call.parameterTypes == listOf(STRING, STRING) && call.returnType == "V"
            } == true
    }
    val thisRegister = (implementation?.registerCount ?: 0) - 1
    val flagRead = code.indices.requireSingle("OpenChat transaction flag read") { index ->
        val instruction = code[index]
        (instruction.opcode == Opcode.IGET_BOOLEAN || instruction.opcode == Opcode.IGET) &&
            instruction.reference<FieldReference>()?.let { field ->
                field.definingClass == definingClass && (field.type == "Z" || field.type == "I")
            } == true
    }
    val flag = code[flagRead] as TwoRegisterInstruction
    val myCreation = code.indices.requireSingle("MyMessage creation") { code[it].creates(myMessage) }
    val othersCreation = code.indices.requireSingle("OthersMessage creation") { code[it].creates(othersMessage) }
    val gate = (flagRead + 1 until minOf(myCreation, othersCreation)).firstOrNull {
        code[it].opcode == Opcode.IF_EQZ
    } ?: throw PatchException("Missing OpenChat transaction flag branch")
    if (delete < 0 || delete >= flagRead || flag.registerB != thisRegister ||
        (code[gate] as OneRegisterInstruction).registerA != flag.registerA ||
        code.none { it.opcode == Opcode.RETURN_OBJECT }
    ) throw PatchException("Unexpected OpenChat unsend transaction")

    val check = MutableMethod(
        ImmutableMethod(
            definingClass, IS_OTHERS_MESSAGE, emptyList(), "Z",
            AccessFlags.PUBLIC.value or AccessFlags.FINAL.value, null, null, implementation,
        ),
    )
    val body = check.implementation ?: throw PatchException("Missing OpenChat sender check body")
    for (index in code.indices.reversed()) {
        when {
            index == delete || index == gate -> body.replaceInstruction(index, BuilderInstruction10x(Opcode.NOP))
            index == myCreation || index == othersCreation || code[index].opcode == Opcode.RETURN_OBJECT -> {
                val result = if (index == othersCreation) 1 else 0
                body.replaceInstruction(index, BuilderInstruction11n(Opcode.CONST_4, 0, result))
                body.addInstruction(index + 1, BuilderInstruction11x(Opcode.RETURN, 0))
            }
        }
    }
    return check
}

private fun MutableMethod.skipOtherPeoplesUnsend(transaction: String) {
    val code = code
    val creation = code.indices.requireSingle("OpenChat transaction creation") { code[it].creates(transaction) }
    val instance = (code[creation] as OneRegisterInstruction).registerA
    val constructor = code.indices.requireSingle("OpenChat transaction constructor call") { index ->
        val instruction = code[index]
        (instruction.opcode == Opcode.INVOKE_DIRECT_RANGE || instruction.opcode == Opcode.INVOKE_DIRECT) &&
            instruction.reference<MethodReference>()?.let {
                it.definingClass == transaction && it.name == "<init>" && it.returnType == "V"
            } == true
    }
    val call = code[constructor] as? RegisterRangeInstruction
    val parameters = call?.reference<MethodReference>()?.parameterTypes
    if (call == null || call.registerCount != 9 || call.startRegister != instance || constructor <= creation ||
        parameters?.size != 7 || !parameters[0].startsWith("L") || !parameters[1].startsWith("L") ||
        parameters[2] != STRING || parameters[3] != "Z" || !parameters[4].startsWith("L") ||
        parameters[5] != STRING || parameters[6] != "J"
    ) throw PatchException("Unexpected OpenChat transaction constructor arguments")

    val guard = (0 until creation).lastOrNull { code[it].opcode == Opcode.IF_NEZ }
        ?: throw PatchException("Missing OpenChat unsend guard")
    val equalityResult = (0 until guard).lastOrNull { code[it].opcode == Opcode.MOVE_RESULT }
        ?: throw PatchException("Missing OpenChat message equality result")
    val equalityCall = code.getOrNull(equalityResult - 1)?.reference<MethodReference>()
    if (equalityCall?.name != "equals" || equalityCall.parameterTypes != listOf(OBJECT) || equalityCall.returnType != "Z" ||
        (code[equalityResult] as OneRegisterInstruction).registerA != (code[guard] as OneRegisterInstruction).registerA
    ) throw PatchException("Unexpected OpenChat unsend guard")

    val skipIndex = code[guard].branchTargetIndex()
    val skip = code.getOrNull(skipIndex)
    if (skip == null || skipIndex <= constructor + 1) throw PatchException("Missing OpenChat unsend exit")

    // Only the constructor call uses its boolean argument.
    val scratch = call.startRegister + 4
    if (scratch > 255) throw PatchException("OpenChat unsend scratch register is out of range")
    addInstructions(
        constructor + 1,
        """
            invoke-virtual/range {v$instance .. v$instance}, $transaction->$IS_OTHERS_MESSAGE()Z
            move-result v$scratch
            if-nez v$scratch, :skip_unsend
        """.trimIndent(),
        ExternalLabel("skip_unsend", skip),
    )
}

val keepUnsentMessagesPatch = patch(
    name = "Keep unsent messages",
    description = "Keeps messages that other people unsend in regular chats and OpenChat.",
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

        val myMessages = messageModel("MyMessage(createdTimeMillis=").matchAll(1..2).map { it.originalClassDef.type }
        val othersMessages = messageModel("OthersMessage(senderDisplayName=").matchAll(1..2).map { it.originalClassDef.type }
        val transaction = openChatTransaction(myMessages, othersMessages).matchAll(1..1).single()
        val code = transaction.originalMethod.code
        val myMessage = myMessages.requireSingle("OpenChat MyMessage") { type -> code.any { it.creates(type) } }
        val othersMessage = othersMessages.requireSingle("OpenChat OthersMessage") { type -> code.any { it.creates(type) } }
        val transactionType = transaction.originalClassDef.type
        val caller = openChatUnsendCaller(transactionType).matchAll(1..1).single().method
        val check = transaction.originalMethod.copyOpenChatSenderCheck(myMessage, othersMessage)
        if (!transaction.classDef.methods.add(check)) throw PatchException("Duplicate OpenChat sender check")
        caller.skipOtherPeoplesUnsend(transactionType)
    }
}
