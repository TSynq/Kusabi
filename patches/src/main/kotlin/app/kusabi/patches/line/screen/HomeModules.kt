package app.kusabi.patches.line.screen

import app.kusabi.patches.line.addStaticHelper
import app.kusabi.patches.line.calls
import app.kusabi.patches.line.code
import app.kusabi.patches.line.reference
import app.kusabi.patches.line.requireSingle
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val SERVICE_LIST = "HOME_SERVICE_LIST"
private const val FEED_POST = "HOME_FEED_POST"
private const val CONTENTS_RECOMMENDATION = "HOME_CONTENTS_RECOMMENDATION"
private const val ARRAY_LIST = "Ljava/util/ArrayList;"
private const val OBJECT = "Ljava/lang/Object;"
private const val ADD_CARD = "kusabiAddCard"
private const val HIDES_MODULE = "kusabiHidesModule"

private object HomeModuleType : Fingerprint(
    name = "<clinit>",
    superclass = "Ljava/lang/Enum;",
    strings = listOf(SERVICE_LIST, FEED_POST, CONTENTS_RECOMMENDATION),
)

private fun Instruction.readsModuleType(type: String): Boolean =
    opcode == Opcode.INVOKE_VIRTUAL && reference<MethodReference>()?.let {
        it.parameterTypes.isEmpty() && it.returnType == type
    } == true

internal fun hideHomeModules(vararg names: String, prefix: String? = null) {
    val enumClass = HomeModuleType.originalClassDef
    val converter = Fingerprint(
        isStatic = true,
        parameters = listOf("L", "L", "Z", "Z"),
        returnType = "L",
        custom = { method, _ -> method.code.take(12).any { it.readsModuleType(enumClass.type) } },
    )
    val helper = converter.classDef.methods.singleOrNull { it.name == HIDES_MODULE }
        ?: converter.addHiddenModuleCheck(enumClass.type)
    val checks = names.joinToString("\n") { name ->
        val field = enumClass.fields.requireSingle("Home module enum constant $name") {
            it.name == name && it.type == enumClass.type && AccessFlags.ENUM.isSet(it.accessFlags)
        }
        """
            sget-object v0, $field
            if-eq p0, v0, :hide
        """.trimIndent()
    }
    val prefixCheck = prefix?.let {
        """
            invoke-virtual {p0}, Ljava/lang/Enum;->name()Ljava/lang/String;
            move-result-object v0
            const-string v1, "$it"
            invoke-virtual {v0, v1}, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z
            move-result v0
            if-nez v0, :hide
        """.trimIndent()
    }.orEmpty()
    helper.addInstructions(
        0,
        """
            if-eqz p0, :next
            $checks
            $prefixCheck
            goto :next
            :hide
            const/4 v0, 0x1
            return v0
        """.trimIndent(),
        ExternalLabel("next", helper.code.first()),
    )
}

/** Makes the converter skip the modules that the returned helper picks, like modules LINE does not support. */
private fun Fingerprint.addHiddenModuleCheck(enumType: String): MutableMethod {
    val original = originalMethod
    val code = original.code
    val read = code.indices.requireSingle("Home module enum read") { code[it].readsModuleType(enumType) }
    val start = read + 2
    val result = code.getOrNull(read + 1) as? OneRegisterInstruction
    val scratch = code.getOrNull(start) as? OneRegisterInstruction
    val mapping = code.getOrNull(start + 4) as? OneRegisterInstruction
    val reset = code.getOrNull(start + 8) as? OneRegisterInstruction
    // The ordinal mapping and its null path both overwrite these registers before using them.
    if (result?.opcode != Opcode.MOVE_RESULT_OBJECT || result.registerA > 15 ||
        scratch?.opcode != Opcode.CONST_4 || code.getOrNull(start + 1)?.opcode != Opcode.IF_NEZ ||
        code.getOrNull(start + 2)?.opcode != Opcode.MOVE ||
        code.getOrNull(start + 3)?.opcode != Opcode.GOTO ||
        mapping?.opcode != Opcode.SGET_OBJECT || mapping.registerA > 15 ||
        reset?.opcode != Opcode.CONST_4 || reset.registerA != mapping.registerA ||
        !code[start + 5].calls("Ljava/lang/Enum;", "ordinal", emptyList(), "I") ||
        code[start + 6].opcode != Opcode.MOVE_RESULT || code[start + 7].opcode != Opcode.AGET ||
        setOf(result.registerA, scratch.registerA, mapping.registerA).size != 3
    ) throw PatchException("Unexpected Home module enum mapping")

    val returns = code.indices.filter { index ->
        val load = code[index]
        if (load.opcode != Opcode.SGET_OBJECT) return@filter false
        val field = load.reference<FieldReference>() ?: return@filter false
        val next = code.getOrNull(index + 1)
        field.definingClass == field.type &&
            next?.opcode == Opcode.RETURN_OBJECT &&
            (load as OneRegisterInstruction).registerA == (next as OneRegisterInstruction).registerA &&
            classDefByOrNull(field.type)?.let {
                it.superclass == original.returnType || original.returnType in it.interfaces
            } == true
    }
    val handlers = original.implementation?.tryBlocks.orEmpty()
        .flatMap { it.exceptionHandlers }.map { it.handlerCodeAddress }.toSet()
    val parseError = returns.requireSingle("Home module parse-error return") { index ->
        code.take(index).sumOf { it.codeUnits } in handlers
    }
    val unsupported = returns.requireSingle("unsupported Home module return") { index ->
        index != parseError && code.getOrNull(index - 1)?.opcode == Opcode.IF_NEZ
    }
    if (returns.size != 2) throw PatchException("Unexpected Home module singleton returns")

    val type = result.registerA
    val temp = scratch.registerA
    val helper = classDef.addStaticHelper(
        HIDES_MODULE, listOf(enumType), "Z", 3,
        """
            const/4 v0, 0x0
            return v0
        """.trimIndent(),
    )
    method.addInstructions(
        start,
        """
            invoke-static {v$type}, ${classDef.type}->$HIDES_MODULE($enumType)Z
            move-result v$temp
            if-eqz v$temp, :original
            sget-object v$temp, ${code[unsupported].reference<FieldReference>()}
            return-object v$temp
        """.trimIndent(),
        ExternalLabel("original", method.code[start]),
    )
    return helper
}

private fun cardDescription(prefix: String, superclass: String? = null) = Fingerprint(
    name = "toString",
    returnType = "Ljava/lang/String;",
    parameters = emptyList(),
    superclass = superclass,
    strings = listOf(prefix),
)

internal fun Instruction.constructorOwner(): String? =
    reference<MethodReference>()?.takeIf {
        opcode in listOf(Opcode.INVOKE_DIRECT, Opcode.INVOKE_DIRECT_RANGE) && it.name == "<init>"
    }?.definingClass

internal fun hideHomeCards(vararg toStringPrefixes: String) {
    val pollen = cardDescription("WeatherPollen(id=").originalClassDef
    val base = pollen.superclass ?: throw PatchException("Missing Home card superclass")
    val summary = cardDescription("NotificationSummary(id=", base).originalClassDef
    val parser = Fingerprint(
        returnType = "Ljava/io/Serializable;",
        parameters = listOf("L", "Lkotlin/coroutines/Continuation;"),
        custom = { method, _ ->
            val constructors = method.code.mapNotNull { it.constructorOwner() }
            pollen.type in constructors && summary.type in constructors
        },
    )
    val code = parser.originalMethod.code
    val constructed = code.mapNotNull { it.constructorOwner() }.toSet()
    val hidden = toStringPrefixes.map { prefix ->
        val card = cardDescription(prefix, base).originalClassDef.type
        if (card !in constructed) throw PatchException("Home card constructor missing for $prefix")
        card
    }
    val owner = parser.classDef
    val method = parser.method
    val helperRef = "${owner.type}->$ADD_CARD($ARRAY_LIST$OBJECT)V"
    val existing = owner.methods.singleOrNull { it.name == ADD_CARD }
    val helper = if (existing != null) {
        existing
    } else {
        val lastCard = code.indexOfLast { instruction ->
            instruction.constructorOwner()?.let { classDefByOrNull(it)?.superclass == base } == true
        }
        val index = lastCard + 3
        val add = code.getOrNull(index)
        if (lastCard < 0 || code.getOrNull(lastCard + 1)?.opcode !in listOf(Opcode.GOTO, Opcode.GOTO_16, Opcode.GOTO_32) ||
            add == null || !add.calls(ARRAY_LIST, "add", listOf(OBJECT), "Z")
        ) throw PatchException("Missing Home card list insertion")
        val (card, arguments) = when {
            add.opcode == Opcode.INVOKE_VIRTUAL && add is FiveRegisterInstruction && add.registerCount == 2 ->
                add.registerD to "{v${add.registerC}, v${add.registerD}}"
            add.opcode == Opcode.INVOKE_VIRTUAL_RANGE && add is RegisterRangeInstruction && add.registerCount == 2 ->
                (add.startRegister + 1) to "{v${add.startRegister} .. v${add.startRegister + 1}}"
            else -> throw PatchException("Unexpected Home card list registers")
        }
        val guard = code[index - 1]
        if (guard.opcode != Opcode.IF_EQZ || (guard as OneRegisterInstruction).registerA != card ||
            (guard as OffsetInstruction).codeOffset != guard.codeUnits + add.codeUnits ||
            code.getOrNull(index + 1)?.opcode == Opcode.MOVE_RESULT
        ) throw PatchException("Unexpected Home card list insertion")

        val invoke = if (add.opcode == Opcode.INVOKE_VIRTUAL_RANGE) "invoke-static/range" else "invoke-static"
        method.replaceInstruction(index, "$invoke $arguments, $helperRef")
        owner.addStaticHelper(
            ADD_CARD, listOf(ARRAY_LIST, OBJECT), "V", 3,
            """
                invoke-virtual {p0, p1}, $ARRAY_LIST->add($OBJECT)Z
                return-void
            """.trimIndent(),
        )
    }
    val skip = helper.code.requireSingle("Home card helper return") { it.opcode == Opcode.RETURN_VOID }
    helper.addInstructions(
        0,
        hidden.joinToString("\n") { "instance-of v0, p1, $it\nif-nez v0, :skip" },
        ExternalLabel("skip", skip),
    )
}
