package app.kusabi.patches.line.account

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.kusabi.patches.line.addStaticHelper
import app.kusabi.patches.line.branchTargetIndex
import app.kusabi.patches.line.calls
import app.kusabi.patches.line.code
import app.kusabi.patches.line.keyIndex
import app.kusabi.patches.line.reference
import app.kusabi.patches.line.requireSingle
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import org.w3c.dom.Element

private const val PLAY_SERVICES = "com.google.android.gms"
private const val MICROG = "app.morphe.android.gms"
private const val GOOGLE_ACCOUNT = "com.google"
private const val MICROG_ACCOUNT = "app.morphe"

/** SHA-1 of LINE's oldest certificate, which is the one Android reports for the original app. */
private const val ORIGINAL_SIGNATURE = "89396dc419292473972813922867e6973d6f5c50"

private const val CHOOSE_ACCOUNT = "com.google.android.gms.common.account.CHOOSE_ACCOUNT"
private const val GET_TOKEN = "com.google.android.gms.auth.GetToken"
private const val SIGN_IN_ACTION = "auth.api.identity.service.signin.START"
private const val IDENTITY_ACTION = "identitycredentials.service.START"
private const val GOOGLE_ID_OPTION = "com.google.android.libraries.identity.googleid.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL"
private const val MICROG_ID_OPTION = "app.morphe.android.libraries.identity.googleid.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL"
private const val CREDENTIAL_RESPONSE = "android.service.credentials.extra.GET_CREDENTIAL_RESPONSE"
private const val CREDENTIAL_TYPE = "androidx.credentials.provider.extra.EXTRA_CREDENTIAL_TYPE"
private const val CONTEXT = "Landroid/content/Context;"
private const val STRING = "Ljava/lang/String;"
private const val ACCOUNT = "Landroid/accounts/Account;"
private const val INTENT = "Landroid/content/Intent;"

private fun Method.loads(value: String) = code.any { it.reference<StringReference>()?.string == value }

/** Sets up the service that hands out tokens, used for the chat backup in Google Drive. */
private val tokenSetup = Fingerprint(
    returnType = "V",
    parameters = emptyList(),
    custom = { method, _ -> method.loads(GET_TOKEN) && method.loads("GoogleAuthUtil") },
)

/** Looks up the account chosen for the chat backup. */
private val backupAccount = Fingerprint(
    returnType = "V",
    parameters = listOf(STRING),
    custom = { method, _ ->
        method.loads(GOOGLE_ACCOUNT) && method.code.any {
            it.calls("Landroid/accounts/AccountManager;", "getAccountsByType", listOf(STRING), "[$ACCOUNT")
        }
    },
)

/** Opens the account chooser for the chat backup. */
private val accountChooser = Fingerprint(
    returnType = INTENT,
    custom = { method, _ -> method.loads(CHOOSE_ACCOUNT) },
)

/** Names the service behind "Sign in with Google". */
private val signInAction = Fingerprint(
    returnType = STRING,
    parameters = emptyList(),
    custom = { method, _ -> method.loads("$PLAY_SERVICES.$SIGN_IN_ACTION") },
)

/** Names the IdentityCredentials service, which the newer "Sign in with Google" uses. */
private val identityCredentialService = Fingerprint(
    returnType = STRING,
    parameters = emptyList(),
    custom = { method, _ -> method.loads("$PLAY_SERVICES.$IDENTITY_ACTION") },
)

private val googleIdOption = Fingerprint(
    returnType = "V",
    parameters = emptyList(),
    custom = { method, _ -> method.name == "<init>" && method.loads(GOOGLE_ID_OPTION) },
)

/** Chooses between Android's credential screen and the one of Play services. */
private val credentialProvider = Fingerprint(
    isStatic = true,
    returnType = "L",
    parameters = listOf("L", "Ljava/lang/Object;"),
    custom = { method, _ ->
        method.loads("androidx.credentials.TYPE_CLEAR_RESTORE_CREDENTIAL") && method.loads("android.software.leanback")
    },
)

/** Reads the answer of the IdentityCredentials service: Android's own classes from Android 14, plain bundles before. */
private val credentialResult = Fingerprint(
    isStatic = true,
    returnType = "V",
    custom = { method, _ -> method.loads(CREDENTIAL_RESPONSE) && method.loads(CREDENTIAL_TYPE) },
)

private fun Fingerprint.only() = matchAll(1..1).single().method

private fun MutableMethod.replaceString(from: String, to: String) {
    val index = code.keyIndex(from)
    replaceInstruction(index, "const-string v${(code[index] as OneRegisterInstruction).registerA}, \"$to\"")
}

private fun MutableMethod.returnFalse() = addInstructions(0, "const/4 v0, 0x0\nreturn v0")

val useMicroGPatch = patch(
    name = "Use Google account with MicroG",
    description = "Uses Morphe MicroG 8.0 or later for Google sign-in and the chat backup in Google Drive.",
    default = false,
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
        declareMicroG()
        redirectBackup()
        redirectSignIn()
    }
}

private fun declareMicroG() = document("AndroidManifest.xml").use { manifest ->
    fun parent(tag: String) = manifest.getElementsByTagName(tag).item(0) ?: throw PatchException("Missing $tag in manifest")
    fun Element.attributes(vararg values: Pair<String, String>) = apply {
        values.forEach { (name, value) -> setAttribute("android:$name", value) }
    }
    parent("queries").appendChild(manifest.createElement("package").attributes("name" to MICROG))
    mapOf(
        "$MICROG.SPOOFED_PACKAGE_NAME" to COMPATIBILITY_LINE.packageName!!,
        "$MICROG.SPOOFED_PACKAGE_SIGNATURE" to ORIGINAL_SIGNATURE,
    ).forEach { (name, value) ->
        parent("application").appendChild(
            manifest.createElement("meta-data").attributes("name" to name, "value" to value),
        )
    }
}

private fun redirectBackup() {
    val setup = tokenSetup.only()
    setup.replaceString(PLAY_SERVICES, MICROG)
    setup.replaceString(GOOGLE_ACCOUNT, MICROG_ACCOUNT)
    val tokens = mutableClassDefBy(setup.definingClass)
    tokens.methods.requireSingle("token request") {
        it.returnType == STRING && it.parameterTypes == listOf(CONTEXT, STRING, STRING)
    }.replaceString(GOOGLE_ACCOUNT, MICROG_ACCOUNT)
    // The newer token service is only looked up in Play services.
    tokens.methods.requireSingle("newer token service check") {
        it.returnType == "Z" && it.parameterTypes == listOf(CONTEXT)
    }.returnFalse()

    backupAccount.only().replaceString(GOOGLE_ACCOUNT, MICROG_ACCOUNT)

    // Android shows the chosen account only to the app that opened the chooser, so LINE has to open it, not MicroG.
    val chooser = accountChooser.only()
    val selected = chooser.code.indices.requireSingle("selected backup account") {
        chooser.code[it].opcode == Opcode.IGET_OBJECT && chooser.code[it].reference<FieldReference>()?.type == ACCOUNT
    }
    val helper = mutableClassDefBy(chooser.definingClass).addStaticHelper(
        "kusabiChooseAccount", listOf(ACCOUNT), INTENT, 8,
        """
            move-object v0, p0
            const/4 v1, 0x0
            const/4 v2, 0x1
            new-array v2, v2, [$STRING
            const/4 v3, 0x0
            const-string v4, "$MICROG_ACCOUNT"
            aput-object v4, v2, v3
            const/4 v3, 0x0
            const/4 v4, 0x0
            const/4 v5, 0x0
            const/4 v6, 0x0
            invoke-static/range {v0 .. v6}, Landroid/accounts/AccountManager;->newChooseAccountIntent(${ACCOUNT}Ljava/util/List;[$STRING$STRING$STRING[${STRING}Landroid/os/Bundle;)$INTENT
            move-result-object v0
            return-object v0
        """.trimIndent(),
    )
    val account = (chooser.code[selected] as TwoRegisterInstruction).registerA
    chooser.addInstructions(selected + 1, """
        invoke-static {v$account}, $helper
        move-result-object v$account
        return-object v$account
    """.trimIndent())
}

private fun redirectSignIn() {
    val option = googleIdOption.only()
    forceCredentialProvider(option.definingClass)
    // MicroG refuses Google's name for this option without showing anything.
    option.replaceString(GOOGLE_ID_OPTION, MICROG_ID_OPTION)
    readMicroGResult()

    // LINE reaches Google sign-in through two service clients: the older Identity SignInClient and
    // the newer IdentityCredentials API. MicroG serves both, so point each at its package and action.
    val signIn = signInAction.only()
    val identity = identityCredentialService.only()

    fun Method.isServicePackage() = returnType == STRING && parameterTypes.isEmpty() && loads(PLAY_SERVICES)
    val base = generateSequence(mutableClassDefBy(signIn.definingClass).superclass) { type ->
        classDefBy(type).superclass?.takeIf { it != "Ljava/lang/Object;" }
    }.map { classDefBy(it) }.firstOrNull { owner -> owner.methods.any { it.isServicePackage() } }
        ?: throw PatchException("Missing Play services client")
    val servicePackage = base.methods.requireSingle("service package") { it.isServicePackage() }

    // The base class reads the package, the action and whether to ask Play services for the service, in this order.
    val connect = base.methods.map { it.code }.requireSingle("service connection") { code ->
        code.any { it.calls(base.type, servicePackage.name, emptyList(), STRING) }
    }
    val packageCall = connect.indices.requireSingle("service package call") {
        connect[it].calls(base.type, servicePackage.name, emptyList(), STRING)
    }
    val actionCall = connect.getOrNull(packageCall + 2)?.reference<MethodReference>()
    val lookup = connect.getOrNull(packageCall + 4)?.reference<MethodReference>()
        ?.takeIf { it.returnType == "Z" && it.parameterTypes.isEmpty() }
    if (lookup == null || actionCall?.returnType != STRING || actionCall.parameterTypes.isNotEmpty()) {
        throw PatchException("Unexpected service connection")
    }

    redirectClient(signIn, "$PLAY_SERVICES.$SIGN_IN_ACTION", "$MICROG.$SIGN_IN_ACTION", servicePackage.name, lookup.name)
    redirectClient(identity, "$PLAY_SERVICES.$IDENTITY_ACTION", "$MICROG.$IDENTITY_ACTION", servicePackage.name, lookup.name)
}

/** Points one GmsClient at MicroG: its start action, its service package, and the Play services check. */
private fun redirectClient(action: MutableMethod, from: String, to: String, packageName: String, lookupName: String) {
    action.replaceString(from, to)
    val client = mutableClassDefBy(action.definingClass)
    client.methods.add(
        MutableMethod(
            ImmutableMethod(
                client.type, packageName, emptyList(), STRING,
                AccessFlags.PUBLIC.value or AccessFlags.FINAL.value, null, null,
                ImmutableMethodImplementation(1, emptyList(), emptyList(), emptyList()),
            ),
        ).apply { addInstructions(0, "const-string v0, \"$MICROG\"\nreturn-object v0") },
    )
    client.methods.requireSingle("service lookup") {
        it.name == lookupName && it.returnType == "Z" && it.parameterTypes.isEmpty()
    }.returnFalse()
}

/** From Android 14, requests go to the system, which only asks Play services. Keep Google sign-in on the in-app provider. */
private fun forceCredentialProvider(option: String) {
    credentialProvider.only().apply {
        val code = code
        val next = code.indices.requireSingle("credential option loop") {
            code[it].calls("Ljava/util/Iterator;", "next", emptyList(), "Ljava/lang/Object;")
        }
        val test = code.getOrNull(next + 3)
        val branch = code.getOrNull(next + 4)
        if (test?.opcode != Opcode.INSTANCE_OF || test !is TwoRegisterInstruction || branch?.opcode != Opcode.IF_NEZ) {
            throw PatchException("Unexpected credential option loop")
        }
        addInstructions(
            next + 3,
            "instance-of v${test.registerA}, v${test.registerB}, $option\nif-nez v${test.registerA}, :play_services",
            ExternalLabel("play_services", code[branch.branchTargetIndex()]),
        )
    }
}

/** MicroG answers with plain bundles on every Android version, and with its own name for the Google credential. */
private fun readMicroGResult() {
    val result = credentialResult.only()
    val version = result.code.indices.requireSingle("Android version check") {
        result.code[it].reference<FieldReference>()?.name == "SDK_INT"
    }
    result.replaceInstruction(version, "const/16 v${(result.code[version] as OneRegisterInstruction).registerA}, 0x21")

    val type = result.code.keyIndex(CREDENTIAL_TYPE) + 2
    val missing = result.code.getOrNull(type + 1)
    if (result.code[type].opcode != Opcode.MOVE_RESULT_OBJECT || missing?.opcode != Opcode.IF_EQZ) {
        throw PatchException("Unexpected credential type check")
    }
    val helper = mutableClassDefBy(result.definingClass).addStaticHelper(
        "kusabiCredentialType", listOf(STRING), STRING, 3,
        """
            const-string v0, "$MICROG_ID_OPTION"
            const-string v1, "$GOOGLE_ID_OPTION"
            invoke-virtual {p0, v0, v1}, $STRING->replace(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)$STRING
            move-result-object v0
            return-object v0
        """.trimIndent(),
    )
    val register = (result.code[type] as OneRegisterInstruction).registerA
    result.addInstructions(type + 2, "invoke-static {v$register}, $helper\nmove-result-object v$register")
}
