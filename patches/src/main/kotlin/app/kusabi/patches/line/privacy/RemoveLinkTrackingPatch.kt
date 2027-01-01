package app.kusabi.patches.line.privacy

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.kusabi.patches.line.addStaticHelper
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch

private const val TRACKING_NAMES =
    "utm_[^&=]*|fbclid|gclid|gbraid|wbraid|dclid|msclkid|yclid|twclid|ttclid|igshid|igsh|mc_cid|mc_eid|_hsenc|_hsmi"
private const val TRACKING_PARAMETER = "(?:$TRACKING_NAMES)(?:=[^&]*)?"
private const val SHARING_PARAMETER = "(?:$TRACKING_NAMES|si)(?:=[^&]*)?"

internal const val TRACKING_QUERY_REGEX =
    "(?i)^(?:$TRACKING_PARAMETER(?:&|\\z))++|(?:&$TRACKING_PARAMETER(?=&|\\z))++"
internal const val SHARING_QUERY_REGEX =
    "(?i)^(?:$SHARING_PARAMETER(?:&|\\z))++|(?:&$SHARING_PARAMETER(?=&|\\z))++"

private const val REMOVE_TRACKING = "kusabiRemoveTracking"
private const val URI_BUILDER = "Landroid/net/Uri\$Builder;"
private val sharingDomains = listOf("youtube.com", "youtu.be", "spotify.com")

val removeLinkTrackingPatch = patch(
    name = "Remove tracking from links",
    description = "Removes common tracking parameters from links opened by LINE.",
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
        val method = BrowserIntent.method
        if (method.parameterTypes.getOrNull(1) != URI || method.parameterTypes.firstOrNull() in listOf("J", "D")) {
            throw PatchException("Missing Uri parameter in browser intent builder")
        }

        BrowserIntent.classDef.addStaticHelper(
            REMOVE_TRACKING, listOf(URI), URI, 4,
            """
                if-eqz p0, :keep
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
                invoke-virtual {p0}, $URI->getEncodedQuery()Ljava/lang/String;
                move-result-object v2
                if-eqz v2, :keep
                invoke-virtual {p0}, $URI->getHost()Ljava/lang/String;
                move-result-object v0
                if-eqz v0, :ordinary
                sget-object v1, Ljava/util/Locale;->ROOT:Ljava/util/Locale;
                invoke-virtual {v0, v1}, Ljava/lang/String;->toLowerCase(Ljava/util/Locale;)Ljava/lang/String;
                move-result-object v0
                ${branchIfHostMatches(lineDomains, "keep")}
                ${branchIfHostMatches(sharingDomains, "sharing")}
                :ordinary
                const-string v1, "${TRACKING_QUERY_REGEX.replace("\\", "\\\\")}"
                goto :strip
                :sharing
                const-string v1, "${SHARING_QUERY_REGEX.replace("\\", "\\\\")}"
                :strip
                const-string v0, ""
                invoke-virtual {v2, v1, v0}, Ljava/lang/String;->replaceAll(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
                move-result-object v1
                invoke-virtual {v2, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
                move-result v0
                if-nez v0, :keep
                invoke-virtual {v1}, Ljava/lang/String;->isEmpty()Z
                move-result v0
                if-eqz v0, :rebuild
                const/4 v1, 0x0
                :rebuild
                invoke-virtual {p0}, $URI->buildUpon()$URI_BUILDER
                move-result-object v0
                invoke-virtual {v0, v1}, $URI_BUILDER->encodedQuery(Ljava/lang/String;)$URI_BUILDER
                invoke-virtual {v0}, $URI_BUILDER->build()$URI
                move-result-object v0
                return-object v0
                :keep
                return-object p0
            """.trimIndent(),
        )
        method.addInstructions(
            0,
            """
                invoke-static/range {p1 .. p1}, ${method.definingClass}->$REMOVE_TRACKING($URI)$URI
                move-result-object p1
            """.trimIndent(),
        )
    }
}
