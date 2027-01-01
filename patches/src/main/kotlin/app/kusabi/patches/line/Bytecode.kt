package app.kusabi.patches.line

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

internal val Method.code get() = implementation?.instructions?.toList().orEmpty()

internal inline fun <reified T> Instruction.reference(): T? = (this as? ReferenceInstruction)?.reference as? T

internal fun Instruction.calls(owner: String, name: String, parameters: List<String>, result: String): Boolean =
    reference<MethodReference>()?.let {
        it.definingClass == owner && it.name == name && it.parameterTypes == parameters && it.returnType == result
    } == true

internal fun <T> Iterable<T>.requireSingle(description: String, predicate: (T) -> Boolean): T =
    filter(predicate).singleOrNull() ?: throw PatchException("Expected one $description")

internal fun List<Instruction>.keyIndex(key: String): Int =
    indices.requireSingle("string load for $key") { this[it].reference<StringReference>()?.string == key }

internal fun Instruction.isGoto() = opcode == Opcode.GOTO || opcode == Opcode.GOTO_16 || opcode == Opcode.GOTO_32

internal fun Instruction.branchTargetIndex(): Int =
    (this as? BuilderOffsetInstruction)?.target?.location?.index
        ?: throw PatchException("Missing target for $opcode")

internal fun configParser(vararg keys: String) = Fingerprint(
    isStatic = true,
    returnType = "L",
    parameters = listOf("Ljava/util/Map;"),
    strings = keys.toList(),
)

/** The parser loads the key, reads the default, then invokes its Map reader. */
internal fun MutableMethod.zeroConfigValue(key: String, type: String = "Z") {
    val instructions = code
    val keyIndex = instructions.keyIndex(key)
    val keyRegister = (instructions[keyIndex] as OneRegisterInstruction).registerA
    val callIndex = keyIndex + 3
    val call = instructions.getOrNull(callIndex) as? FiveRegisterInstruction
    val reference = instructions.getOrNull(callIndex)?.reference<MethodReference>()
    val parameters = when (type) {
        "Z" -> listOf("Ljava/lang/String;", "Ljava/util/Map;", "Z")
        else -> listOf("I", "Ljava/lang/String;", "Ljava/util/Map;")
    }
    val result = instructions.getOrNull(callIndex + 1)
    if (call == null || call.opcode != Opcode.INVOKE_STATIC || reference?.parameterTypes != parameters ||
        reference.returnType != type || (if (type == "Z") call.registerC else call.registerD) != keyRegister ||
        result?.opcode != Opcode.MOVE_RESULT || result !is OneRegisterInstruction
    ) {
        throw PatchException("Missing Map read for $key")
    }
    replaceInstruction(callIndex + 1, "const/16 v${result.registerA}, 0x0")
}

internal fun MutableClass.addStaticHelper(
    name: String,
    parameters: List<String>,
    result: String,
    registers: Int,
    body: String,
    visibility: AccessFlags = AccessFlags.PRIVATE,
): MutableMethod {
    val method = MutableMethod(
        ImmutableMethod(
            type, name, parameters.map { ImmutableMethodParameter(it, null, null) }, result,
            visibility.value or AccessFlags.STATIC.value, null, null,
            ImmutableMethodImplementation(registers, emptyList(), emptyList(), emptyList()),
        ),
    )
    method.addInstructions(0, body)
    if (!methods.add(method)) throw PatchException("Duplicate helper $name in $type")
    return method
}
