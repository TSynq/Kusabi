package app.kusabi.feature.patcher.data

import app.kusabi.feature.patcher.domain.RejectedPatchFile
import app.kusabi.feature.patcher.domain.RejectedPatchFile.Reason
import java.util.zip.ZipEntry

internal const val APK_MANIFEST = "AndroidManifest.xml"

internal sealed interface PatchFileContents {
    data object SingleApk : PatchFileContents
    data class Archive(val apks: List<ZipEntry>) : PatchFileContents
}

internal fun patchFileContents(entries: List<ZipEntry>): PatchFileContents {
    if (entries.distinctBy { it.name }.size != entries.size) {
        throw RejectedPatchFile(Reason.DUPLICATE_NAMES)
    }
    val files = entries.filterNot { it.isDirectory }
    if (files.any { it.name == APK_MANIFEST }) return PatchFileContents.SingleApk

    val apks = files.filter { it.name.endsWith(".apk", ignoreCase = true) }
    if (apks.isEmpty()) throw RejectedPatchFile(Reason.NO_BASE)
    if (apks.distinctBy { it.name.substringAfterLast('/').substringAfterLast('\\').lowercase() }.size != apks.size) {
        throw RejectedPatchFile(Reason.DUPLICATE_NAMES)
    }
    return PatchFileContents.Archive(apks)
}

private val abiQualifiers = setOf("arm64_v8a", "armeabi_v7a", "armeabi", "x86_64", "x86", "riscv64", "mips64", "mips")

internal data class ApkSplitInfo(
    val name: String?,
    val requiredTypes: Set<String> = emptySet(),
    val types: Set<String> = emptySet(),
    val isRequired: Boolean = false,
)

internal fun selectSplits(
    apks: List<ApkSplitInfo>,
    supportedAbis: List<String>,
    splitsRequired: Boolean,
): List<String> {
    val names = apks.mapNotNull { it.name }
    if (names.toSet().size != names.size) throw RejectedPatchFile(Reason.DUPLICATE_NAMES)

    val qualifiers = names.associateWith { name ->
        name.removePrefix("split_").removeSuffix(".apk").takeIf { it.startsWith("config.") }
            ?.removePrefix("config.")?.replace('-', '_')
    }
    val availableAbis = qualifiers.values.filter { it in abiQualifiers }.toSet()
    val abi = supportedAbis.map { it.replace('-', '_') }.firstOrNull { it in availableAbis }
    if (availableAbis.isNotEmpty() && abi == null) throw RejectedPatchFile(Reason.UNSUPPORTED_ABI)
    val selected = names.filter { qualifiers[it] !in abiQualifiers || qualifiers[it] == abi }
    val selectedApks = apks.filter { it.name == null || it.name in selected }
    val providedTypes = selectedApks.flatMap { it.types }.toSet()
    if ((selected.isEmpty() && (splitsRequired || selectedApks.any { it.isRequired })) ||
        selectedApks.any { !providedTypes.containsAll(it.requiredTypes) }
    ) {
        throw RejectedPatchFile(Reason.MISSING_SPLITS)
    }
    return selected
}

internal fun requireInstallSpace(usableBytes: Long, signedApkSizes: List<Long>) {
    if (usableBytes < signedApkSizes.sum()) throw RejectedPatchFile(Reason.NOT_ENOUGH_SPACE)
}

internal fun requireUpdateVersion(fileVersion: Long, updatableVersion: Long?) {
    if (updatableVersion != null && fileVersion < updatableVersion) {
        throw RejectedPatchFile(Reason.OLDER_THAN_INSTALLED)
    }
}
