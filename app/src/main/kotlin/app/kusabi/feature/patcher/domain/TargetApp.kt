package app.kusabi.feature.patcher.domain

/** LINE, as installed on this device. */
sealed interface TargetApp {
    data object NotInstalled : TargetApp

    /** Not signed by the developer of the app, so it is already patched. */
    data class Modified(val version: String) : TargetApp

    data class Unsupported(val version: String) : TargetApp

    data class Patchable(val version: String) : TargetApp
}

interface TargetAppRepository {
    val supportedVersions: List<String>

    suspend fun find(): TargetApp
}
