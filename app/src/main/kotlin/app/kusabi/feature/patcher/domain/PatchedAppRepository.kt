package app.kusabi.feature.patcher.domain

enum class PatchStep { PATCHING, WRITING, SIGNING }

data class PatchProgress(val step: PatchStep, val donePatches: Int)

class RejectedPatchFile(val reason: Reason, cause: Throwable? = null) : Exception(cause) {
    enum class Reason {
        UNREADABLE, NO_BASE, NOT_ORIGINAL, MISMATCHED_APKS,
        MISSING_SPLITS, UNSUPPORTED_ABI, DUPLICATE_NAMES, NOT_ENOUGH_SPACE, ANDROID_TOO_OLD, OLDER_THAN_INSTALLED,
    }
}

class UnsupportedPatchVersion(val version: String) : Exception()

/** The patched copy of the app. Keep it until it is installed or the user confirms discarding it. */
interface PatchedAppRepository {
    /** The patches in the ready copy, or null if there is no copy. */
    suspend fun readyPatches(): Set<LinePatch>?

    fun canInstall(): Boolean

    /** Creates the patched copy from the chosen file or, with no URI, from the installed app. */
    suspend fun create(
        selectedPatches: Set<LinePatch>,
        fileUri: String? = null,
        allowUnsupportedVersion: Boolean = false,
        onProgress: (PatchProgress) -> Unit,
    )

    /** Installs the patched copy, and deletes it afterwards. False if the user cancelled. */
    suspend fun install(): Boolean

    suspend fun discard()
}
