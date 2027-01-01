package app.kusabi.patches.line.ads

import app.kusabi.patches.line.code
import app.kusabi.patches.line.reference
import app.kusabi.patches.line.requireSingle
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.PatchException
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.value.StringEncodedValue

/** Describes one ad in the feeds of Home, the friend list and the OpenChat tab. */
private object FeedAdToString : Fingerprint(
    name = "toString",
    returnType = "Ljava/lang/String;",
    parameters = emptyList(),
    strings = listOf("AdModel(mediaPage=", ", adJson="),
)

/** Turns a feed ad into the list of rows to show. An empty list is LINE's own answer for a missing ad. */
private object FeedAdRows : Fingerprint(
    name = "invokeSuspend",
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Ljava/lang/Object;"),
    custom = { _, owner ->
        owner.annotations.any { annotation ->
            annotation.elements.any {
                (it.value as? StringEncodedValue)?.value ==
                    "com.linecorp.line.gcs.ad.GcsAdModuleController\$createViewDataFlow\$1"
            }
        }
    },
)

/** All feeds share one ad row, so each patch hides only the pages it is responsible for. */
internal fun hideFeedAds(pagePrefix: String) {
    val mediaPage = FeedAdToString.originalMethod.code
        .firstNotNullOfOrNull { it.reference<FieldReference>() }
        ?: throw PatchException("Missing feed ad page")
    val original = FeedAdRows.originalMethod
    val code = original.code
    val fields = code.filter { it.opcode == Opcode.IGET_OBJECT }.mapNotNull { it.reference<FieldReference>() }.distinct()
    val adField = fields.requireSingle("feed ad field") { it.type == mediaPage.definingClass }
    val stateField = fields.requireSingle("feed ad state") {
        it.definingClass == original.definingClass && it.type == adField.definingClass
    }
    // Another patch may already have added the same return.
    val emptyList = code.indices.filter {
        code[it].opcode == Opcode.SGET_OBJECT && code.getOrNull(it + 1)?.opcode == Opcode.RETURN_OBJECT
    }.mapNotNull { code[it].reference<FieldReference>() }.distinct().singleOrNull()
        ?: throw PatchException("Missing empty feed ad result")

    FeedAdRows.method.addInstructionsWithLabels(
        0,
        """
            iget-object v0, p0, $stateField
            iget-object v0, v0, $adField
            iget-object v0, v0, $mediaPage
            const/4 v1, 0x1
            const/4 v2, 0x0
            const-string v3, "$pagePrefix"
            const/4 v4, 0x0
            const/16 v5, ${pagePrefix.length}
            invoke-virtual/range {v0 .. v5}, Ljava/lang/String;->regionMatches(ZILjava/lang/String;II)Z
            move-result v0
            if-eqz v0, :show
            sget-object v0, $emptyList
            return-object v0
            :show
            nop
        """.trimIndent(),
    )
}
