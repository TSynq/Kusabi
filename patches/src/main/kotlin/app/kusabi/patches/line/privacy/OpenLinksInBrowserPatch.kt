package app.kusabi.patches.line.privacy

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.kusabi.patches.line.addStaticHelper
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
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private const val URI = "Landroid/net/Uri;"
private const val EXTERNAL = "EXTERNAL_WITHOUT_CUSTOMTABS"
private const val IN_APP = "IN_APP_BROWSER_OR_EXTERNAL_APP"
private const val OPEN_IN_APP = "openInAppBrowser"
private const val SHOULD_OPEN_EXTERNALLY = "kusabiShouldOpenExternally"

private val lineDomains = listOf(
    "line.me", "lin.ee", "line-apps.com", "line-scdn.net", "line.biz", "line.naver.jp", "linecorp.com", "lycorp.co.jp",
)

/** Chooses the browser mode and builds the OpenUriActivity intent. */
private object BrowserIntent : Fingerprint(
    returnType = "Landroid/content/Intent;",
    isStatic = true,
    strings = listOf(OPEN_IN_APP),
    filters = listOf(
        fieldAccess(name = "FORCE_EXTERNAL", opcode = Opcode.SGET_OBJECT),
        fieldAccess(name = IN_APP, opcode = Opcode.SGET_OBJECT),
        fieldAccess(name = EXTERNAL, opcode = Opcode.SGET_OBJECT),
    ),
)

val openLinksInBrowserPatch = patch(
    name = "Open ordinary web links in the browser",
    description = "Opens ordinary links outside LINE. Links to LINE and links with their own browser setting keep their existing routing.",
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
        val method = BrowserIntent.method
        val code = method.code
        val forceIndex = code.indices.requireSingle("FORCE_EXTERNAL mode load") {
            code[it].opcode == Opcode.SGET_OBJECT && code[it].reference<FieldReference>()?.name == "FORCE_EXTERNAL"
        }
        val force = code[forceIndex].reference<FieldReference>()!!
        val branch = code.getOrNull(forceIndex + 1) as? TwoRegisterInstruction
        val scratch = (code[forceIndex] as OneRegisterInstruction).registerA
        val query = code.requireSingle("browser query parameter read") {
            it.calls(URI, "getQueryParameter", listOf("Ljava/lang/String;"), "Ljava/lang/String;")
        } as FiveRegisterInstruction
        if (branch?.opcode != Opcode.IF_EQ || branch.registerB != scratch ||
            method.parameterTypes.getOrNull(2) != force.definingClass
        ) throw PatchException("Missing FORCE_EXTERNAL mode comparison")
        val default = classDefBy(force.definingClass).fields.requireSingle("DEFAULT browser mode") {
            it.name == "DEFAULT" && it.type == force.type
        }

        BrowserIntent.classDef.addStaticHelper(
            SHOULD_OPEN_EXTERNALLY, listOf(URI), "Z", 3,
            """
                invoke-virtual {p0}, $URI->isHierarchical()Z
                move-result v0
                if-eqz v0, :keep
                invoke-virtual {p0}, $URI->getScheme()Ljava/lang/String;
                move-result-object v0
                const-string v1, "http"
                invoke-virtual {v1, v0}, Ljava/lang/String;->equalsIgnoreCase(Ljava/lang/String;)Z
                move-result v1
                if-nez v1, :web
                const-string v1, "https"
                invoke-virtual {v1, v0}, Ljava/lang/String;->equalsIgnoreCase(Ljava/lang/String;)Z
                move-result v1
                if-eqz v1, :keep
                :web
                const-string v1, "$OPEN_IN_APP"
                invoke-virtual {p0, v1}, $URI->getQueryParameter(Ljava/lang/String;)Ljava/lang/String;
                move-result-object v0
                if-nez v0, :keep
                invoke-virtual {p0}, $URI->getHost()Ljava/lang/String;
                move-result-object v0
                if-eqz v0, :keep
                sget-object v1, Ljava/util/Locale;->ROOT:Ljava/util/Locale;
                invoke-virtual {v0, v1}, Ljava/lang/String;->toLowerCase(Ljava/util/Locale;)Ljava/lang/String;
                move-result-object v0
                ${lineDomains.joinToString("\n") { domain ->
                    """
                        const-string v1, "$domain"
                        invoke-virtual {v0, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
                        move-result v1
                        if-nez v1, :keep
                        const-string v1, ".$domain"
                        invoke-virtual {v0, v1}, Ljava/lang/String;->endsWith(Ljava/lang/String;)Z
                        move-result v1
                        if-nez v1, :keep
                    """.trimIndent()
                }}
                const/4 v0, 0x1
                return v0
                :keep
                const/4 v0, 0x0
                return v0
            """.trimIndent(),
        )
        val mode = branch.registerA
        val uri = query.registerC
        method.addInstructions(
            forceIndex,
            """
                sget-object v$scratch, $default
                if-ne v$mode, v$scratch, :original
                invoke-static/range {v$uri .. v$uri}, ${method.definingClass}->$SHOULD_OPEN_EXTERNALLY($URI)Z
                move-result v$scratch
                if-eqz v$scratch, :original
                sget-object v$mode, $force
            """.trimIndent(),
            ExternalLabel("original", code[forceIndex]),
        )
    }
}
