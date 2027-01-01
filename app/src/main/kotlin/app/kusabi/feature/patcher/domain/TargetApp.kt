package app.kusabi.feature.patcher.domain

/** LINE, as installed on this device. */
sealed interface TargetApp {
    data object NotInstalled : TargetApp

    /** Signed with this Kusabi's key. */
    data class Updatable(val version: String) : TargetApp

    /** Signed by someone other than LINE or this Kusabi. */
    data class Modified(val version: String) : TargetApp

    data class Unsupported(val version: String) : TargetApp

    data class Patchable(val version: String) : TargetApp
}

interface TargetAppRepository {
    val supportedVersions: List<String>

    suspend fun find(): TargetApp
}
