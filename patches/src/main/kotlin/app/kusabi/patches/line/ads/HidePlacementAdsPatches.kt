package app.kusabi.patches.line.ads

import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.kusabi.patches.line.calls
import app.kusabi.patches.line.code
import app.kusabi.patches.line.configParser
import app.kusabi.patches.line.reference
import app.kusabi.patches.line.zeroConfigValue
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.returnEarly
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private const val HOME_TOP = "function.hometab.ads.displayrate"
private const val HOME_BOTTOM = "function.hometab.ads.displayrate.bottom"
private const val HOME_GOOGLE = "function.hometab.ad_rc.enabled"
private const val CHAT_HEADER = "function.official_account.talkroom_ad"
private const val ALBUM_DETAIL = "function.album.ad.enabled"
private const val ALBUM_LIST = "function.moa.album.ad.enabled"
private const val NOTE_AD = "function.note.ad.enabled"
private const val OPENCHAT_EMBEDDED = "function.square.chatroom.integration_ad.enabled"

/** Requests the performance ad shown on Home. */
private object HomePerformanceAd : Fingerprint(
    returnType = "Ljava/io/Serializable;",
    parameters = listOf("Ljava/lang/String;", "L"),
    custom = { method, _ ->
        val exceptions = method.implementation?.tryBlocks.orEmpty()
            .flatMap { it.exceptionHandlers }.map { it.exceptionType }.toSet()
        exceptions.containsAll(
            listOf("Ljava/util/concurrent/TimeoutException;", "Ljava/util/NoSuchElementException;", "Ljava/net/UnknownHostException;"),
        )
    },
)

/** Reads the Home display rates and Google ad switch. */
private val homeAdConfig = configParser(HOME_TOP, HOME_BOTTOM, HOME_GOOGLE)

/** Reads ad settings for Official Account chat headers. */
private val chatHeaderConfig = configParser(CHAT_HEADER, "$CHAT_HEADER.use_v2")

/** Reads the ad switches for the album detail and list screens. */
private val albumAdConfig = configParser(ALBUM_DETAIL, ALBUM_LIST)

/** Reads ad settings for ordinary Notes. */
private val notesConfig = configParser(NOTE_AD, "function.note.ad.end_inventory_key")

/** Reads the switch for ads inserted into OpenChat messages. */
private val openChatConfig = configParser(OPENCHAT_EMBEDDED, "function.square.chatroom.integration_ad.embed_ad_interval_minutes")

private fun Method.openChatAdOwner(): String? {
    val fields = code.filter { it.opcode == Opcode.SGET_OBJECT }.mapNotNull { it.reference<FieldReference>() }
    return fields.filter { it.definingClass == it.type }.groupBy { it.definingClass }
        .filterValues { entries -> entries.map { it.name }.containsAll(listOf("NONE", "LAD", "GOOGLE")) }
        .keys.singleOrNull()
}

/** Picks an ad provider for native OpenChat placements. */
private object OpenChatAdProvider : Fingerprint(
    returnType = "Ljava/lang/Enum;",
    parameters = listOf("L", "Ljava/lang/String;", "L"),
    custom = { method, _ -> method.openChatAdOwner() != null },
)

/** Registers Wallet ad slots and starts loading them. */
private object WalletAdRegistration : Fingerprint(
    returnType = "V",
    parameters = listOf("Ljava/util/LinkedHashMap;"),
    custom = { method, _ ->
        val code = method.code
        code.any { it.reference<FieldReference>()?.type == "Lcom/linecorp/line/wallet/impl/ad/admolin/WalletAdvertiseViewModel;" } &&
            code.any { it.calls("Ljava/util/Map;", "isEmpty", emptyList(), "Z") } &&
            code.any { it.calls("Ljava/util/Map;", "put", listOf("Ljava/lang/Object;", "Ljava/lang/Object;"), "Ljava/lang/Object;") }
    },
)

val hideHomeAdsPatch = patch(
    name = "Hide Home ads",
    description = "Hides the ads at the top and bottom of Home and between its contents.",
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
        HomePerformanceAd.method.returnEarly(null)
        homeAdConfig.method.apply {
            zeroConfigValue(HOME_TOP, "I")
            zeroConfigValue(HOME_BOTTOM, "I")
            zeroConfigValue(HOME_GOOGLE)
        }
        hideFeedAds("GCS_HOME")
    }
}

val hideChatRoomAdsPatch = patch(
    name = "Hide chat room ads",
    description = "Hides the ad above Official Account conversations.",
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute { chatHeaderConfig.method.zeroConfigValue(CHAT_HEADER) }
}

val hideAlbumAdsPatch = patch(
    name = "Hide album ads",
    description = "Hides ads in albums and the all-albums list.",
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
        albumAdConfig.method.apply {
            zeroConfigValue(ALBUM_DETAIL)
            zeroConfigValue(ALBUM_LIST)
        }
    }
}

val hideNoteAdsPatch = patch(
    name = "Hide Notes ads",
    description = "Hides ads in the regular Notes list and note details.",
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute { notesConfig.method.zeroConfigValue(NOTE_AD) }
}

val hideOpenChatAdsPatch = patch(
    name = "Hide OpenChat ads",
    description = "Hides ads in OpenChat rooms, Notes, threads, and the OpenChat tab.",
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute {
        val method = OpenChatAdProvider.method
        val owner = OpenChatAdProvider.originalMethod.openChatAdOwner()
            ?: throw PatchException("Missing OpenChat ad provider enum")
        val code = method.code
        val index = code.indices.firstOrNull { index ->
            val load = code[index]
            val result = code.getOrNull(index + 1)
            load.opcode == Opcode.SGET_OBJECT &&
                load.reference<FieldReference>()?.let { it.definingClass == owner && it.name == "NONE" } == true &&
                result?.opcode == Opcode.RETURN_OBJECT &&
                (load as OneRegisterInstruction).registerA == (result as OneRegisterInstruction).registerA
        } ?: throw PatchException("Missing OpenChat NONE return")
        val register = (code[index] as OneRegisterInstruction).registerA
        method.addInstructions(0, "sget-object v$register, ${code[index].reference<FieldReference>()}\nreturn-object v$register")
        openChatConfig.method.zeroConfigValue(OPENCHAT_EMBEDDED)
        hideFeedAds("GCS_OPENCHAT")
    }
}

val hideWalletAdsPatch = patch(
    name = "Hide Wallet ads",
    description = "Hides the Wallet ads, including big banners and carousels. LINE's own campaigns may remain.",
) {
    compatibleWith(COMPATIBILITY_LINE)
    execute { WalletAdRegistration.method.returnEarly() }
}
