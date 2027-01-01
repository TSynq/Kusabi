package app.kusabi.patches.line.screen

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.kusabi.patches.line.addStaticHelper
import app.kusabi.patches.line.calls
import app.kusabi.patches.line.code
import app.kusabi.patches.line.keyIndex
import app.kusabi.patches.line.reference
import app.kusabi.patches.line.requireSingle
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.returnEarly
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

val hideHomeServicesPatch = patch(
    name = "Hide Home services",
    description = "Hides the service shortcuts and recently used services on Home.",
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
        hideHomeModules("HOME_SERVICE_LIST")
        hideHomeCards("FixedService(id=", "RecentlyUsedService(id=")
    }
}

private const val PAGE_ID = "GcsPageEntity(pageUniqueId="
private const val NEXT_TOKEN = ", nextPaginationToken="
private const val STRING = "Ljava/lang/String;"
private const val PAGINATION_TOKEN = "kusabiHomePaginationToken"

private object PageDescription : Fingerprint(
    name = "toString",
    returnType = STRING,
    parameters = emptyList(),
    strings = listOf(PAGE_ID, NEXT_TOKEN),
)

private fun stopHomePagination() {
    val owner = PageDescription.classDef
    val description = PageDescription.originalMethod.code
    val page = description.keyIndex(PAGE_ID)
    val token = description.keyIndex(NEXT_TOKEN)
    val pageField = description.subList(page + 1, token).firstOrNull {
        it.opcode == Opcode.IGET_OBJECT && it.reference<FieldReference>()?.type == STRING
    }?.reference<FieldReference>() ?: throw PatchException("Missing page ID field")
    val tokenField = description.drop(token + 1).firstOrNull {
        it.opcode == Opcode.IGET_OBJECT && it.reference<FieldReference>()?.type == STRING
    }?.reference<FieldReference>() ?: throw PatchException("Missing pagination token field")

    val constructor = owner.methods.requireSingle("page entity constructor") { method ->
        method.name == "<init>" && method.code.any { it.opcode == Opcode.IPUT_OBJECT && it.reference<FieldReference>() == pageField } &&
            method.code.any { it.opcode == Opcode.IPUT_OBJECT && it.reference<FieldReference>() == tokenField }
    }
    val code = constructor.code
    val pageStore = code.requireSingle("page ID assignment") {
        it.opcode == Opcode.IPUT_OBJECT && it.reference<FieldReference>() == pageField
    } as TwoRegisterInstruction
    val tokenStore = code.requireSingle("pagination token assignment") {
        it.opcode == Opcode.IPUT_OBJECT && it.reference<FieldReference>() == tokenField
    } as TwoRegisterInstruction
    val superclassCall = code.indices.requireSingle("page entity superclass constructor call") {
        code[it].calls("Ljava/lang/Object;", "<init>", emptyList(), "V")
    }
    val pageRegister = pageStore.registerA
    val tokenRegister = tokenStore.registerA
    val parameterTypes = constructor.parameterTypes.flatMap { type ->
        if (type == "J" || type == "D") listOf(type, null) else listOf(type)
    }
    val receiver = (constructor.implementation?.registerCount ?: 0) - parameterTypes.size - 1
    if (tokenRegister != pageRegister + 2 ||
        (pageRegister..tokenRegister).any { parameterTypes.getOrNull(it - receiver - 1) != STRING } ||
        pageStore.registerB != receiver || tokenStore.registerB != receiver ||
        superclassCall >= code.indexOf(pageStore) || superclassCall >= code.indexOf(tokenStore)
    ) throw PatchException("Unexpected page entity constructor registers")

    // The ID, order request ID and token are adjacent parameter registers.
    owner.addStaticHelper(
        PAGINATION_TOKEN, listOf(STRING, STRING, STRING), STRING, 4,
        """
            const-string v0, "home-tab-page-v2"
            invoke-virtual {v0, p0}, $STRING->equals(Ljava/lang/Object;)Z
            move-result v0
            if-eqz v0, :keep
            const-string p2, ""
            :keep
            return-object p2
        """.trimIndent(),
    )
    constructor.addInstructions(
        superclassCall + 1,
        """
            invoke-static/range {v$pageRegister .. v$tokenRegister}, ${owner.type}->$PAGINATION_TOKEN($STRING$STRING$STRING)$STRING
            move-result-object v$tokenRegister
        """.trimIndent(),
    )
}

val hideHomeRecommendationsPatch = patch(
    name = "Hide Home recommendations",
    description = "Hides recommended content and stops loading more Home feed pages.",
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
        hideHomeModules("HOME_CONTENTS_RECOMMENDATION", prefix = "HOME_FEED_")
        stopHomePagination()
    }
}

private object TodayBirthdayDescription : Fingerprint(
    name = "toString",
    returnType = STRING,
    parameters = emptyList(),
    strings = listOf("GcsTodayBirthdayFriendViewData(mid="),
)

val hideHomeBirthdaysPatch = patch(
    name = "Hide Home birthdays",
    description = "Hides birthday cards and reminders on Home.",
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
        hideHomeCards("MyBirthday(id=", "PreBirthday(id=")
        val birthday = TodayBirthdayDescription.originalClassDef.type
        Fingerprint(
            name = "invoke",
            returnType = "Ljava/lang/Object;",
            parameters = List(3) { "Ljava/lang/Object;" },
            custom = { method, _ -> method.code.any { it.constructorOwner() == birthday } },
        ).method.returnEarly(null)
    }
}
