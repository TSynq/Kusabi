package app.kusabi.patches.line.privacy

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.kusabi.patches.line.calls
import app.kusabi.patches.line.code
import app.kusabi.patches.line.configParser
import app.kusabi.patches.line.reference
import app.kusabi.patches.line.requireSingle
import app.kusabi.patches.line.zeroConfigValue
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val UTS = "function.tracking_service.uts.enabled"
private const val CRASHLYTICS = "function.client_internal.enable_crashlytics"
private const val OPENED_LINKS = "function.client_internal.url_usage_tracking.enabled"
private const val OFFICIAL_ACCOUNT = "function.official_account.talkroom_event_tracking"

private val responseParameters = listOf("I", "Ljava/lang/String;", "Ljava/util/Map;")

/** Formats UTS HTTP errors and identifies the response object. */
private object UtsResponse : Fingerprint(
    returnType = "Ljava/lang/String;",
    strings = listOf("[HttpError] statusCode = "),
    custom = { _, owner -> owner.methods.any { method -> method.code.any { it.reference<StringReference>()?.string == "UTS." } } },
)

/** Executes the synchronous UTS upload or configuration request. */
private fun utsTransport(response: String) = Fingerprint(
    isStatic = true,
    returnType = response,
    parameters = listOf("L"),
    custom = { method, _ ->
        method.code.any { it.opcode == Opcode.INVOKE_INTERFACE && it.reference<MethodReference>()?.let { ref ->
            ref.name == "execute" && ref.definingClass == method.parameterTypes.single() &&
                ref.parameterTypes.isEmpty() && ref.returnType.startsWith("L")
        } == true } && method.code.any { it.calls(response, "<init>", responseParameters, "V") }
    },
)

/** Supplies the Firebase Performance collection deactivation flag's metadata name. */
private object PerformanceDeactivatedKey : Fingerprint(
    returnType = "Ljava/lang/String;",
    parameters = emptyList(),
    strings = listOf("firebase_performance_collection_deactivated"),
)

/** Checks the SDK's deactivation flag before consulting its other collection settings. */
private fun performanceDeactivated(key: String) = Fingerprint(
    returnType = "Ljava/lang/Boolean;",
    parameters = emptyList(),
    custom = { method, _ ->
        val code = method.code
        code.any { it.opcode == Opcode.SGET_OBJECT && it.reference<FieldReference>()?.let { ref ->
            ref.definingClass == key && ref.type == key
        } == true } &&
            code.any { it.opcode == Opcode.SGET_OBJECT && it.reference<FieldReference>()?.let { ref ->
                ref.definingClass == "Ljava/lang/Boolean;" && ref.name == "FALSE"
            } == true }
    },
)

/** Gives LINE's Sentry address to the error reporter. */
private object SentrySetup : Fingerprint(
    returnType = "V",
    parameters = listOf("Lio/sentry/android/core/SentryAndroidOptions;"),
    custom = { method, _ -> method.code.any { it.isSentryAddress() } },
)

private fun Instruction.isSentryAddress() =
    reference<StringReference>()?.string?.let { it.startsWith("https://") && "sentry.io/" in it } == true

val stopUsageTrackingPatch = patch(
    name = "Stop some usage tracking",
    description = "Stops usage records, records of opened links and Official Account chats, and crash and speed reports. Other records may still be sent.",
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
        val response = UtsResponse.originalMethod.definingClass
        val transport = utsTransport(response).method
        val constructor = transport.code.requireSingle("UTS response constructor call") {
            it.opcode == Opcode.INVOKE_DIRECT && it.calls(response, "<init>", responseParameters, "V")
        } as FiveRegisterInstruction
        val result = "v${constructor.registerC}"
        val status = "v${constructor.registerD}"
        val body = "v${constructor.registerE}"
        val headers = "v${constructor.registerF}"
        transport.addInstructions(0, """
            new-instance $result, $response
            const/16 $status, 0xcc
            const-string $body, ""
            invoke-static {}, Ljava/util/Collections;->emptyMap()Ljava/util/Map;
            move-result-object $headers
            invoke-direct {$result, $status, $body, $headers}, ${constructor.reference<MethodReference>()}
            return-object $result
        """.trimIndent())

        val deactivated = performanceDeactivated(PerformanceDeactivatedKey.originalMethod.definingClass).method
        deactivated.addInstructions(0, """
            sget-object v0, Ljava/lang/Boolean;->TRUE:Ljava/lang/Boolean;
            return-object v0
        """.trimIndent())

        listOf(UTS, CRASHLYTICS, OPENED_LINKS, OFFICIAL_ACCOUNT).forEach { configParser(it).method.zeroConfigValue(it) }

        // Sentry turns itself off when its address is empty.
        SentrySetup.method.apply {
            val address = code.indices.requireSingle("Sentry address") { code[it].isSentryAddress() }
            val register = (code[address] as OneRegisterInstruction).registerA
            replaceInstruction(address, "const-string v$register, \"\"")
        }
    }
}
