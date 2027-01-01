package app.kusabi.feature.patcher.data

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import app.kusabi.feature.patcher.domain.TargetApp
import app.kusabi.feature.patcher.domain.TargetAppRepository
import app.kusabi.patches.line.COMPATIBILITY_LINE
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Also declared in the <queries> of AndroidManifest.xml.
internal val TARGET_PACKAGE = COMPATIBILITY_LINE.packageName!!

internal fun isLineCertificate(certificate: ByteArray): Boolean =
    MessageDigest.getInstance("SHA-256").digest(certificate).toHexString() in COMPATIBILITY_LINE.signatures!!

internal fun PackageInfo.isOriginal() = signingInfo?.signingCertificateHistory.orEmpty().any {
    isLineCertificate(it.toByteArray())
}

internal fun PackageManager.findLine(): PackageInfo? = try {
    getPackageInfo(TARGET_PACKAGE, PackageManager.GET_SIGNING_CERTIFICATES)
} catch (_: PackageManager.NameNotFoundException) {
    null
}

class InstalledTargetAppRepository(context: Context) : TargetAppRepository {
    private val packageManager = context.packageManager
    private val signingKey = signingKey(context.filesDir)
    override val supportedVersions = COMPATIBILITY_LINE.targets.mapNotNull { it.version }

    override suspend fun find(): TargetApp = withContext(Dispatchers.IO) {
        // One call for everything, because the app can be removed between two calls.
        val info = packageManager.findLine() ?: return@withContext TargetApp.NotInstalled
        val version = info.versionName.orEmpty()
        when {
            !info.isOriginal() -> if (info.isSignedByKusabi(signingKey)) {
                TargetApp.Updatable(version)
            } else {
                TargetApp.Modified(version)
            }
            !COMPATIBILITY_LINE.supports(version) -> TargetApp.Unsupported(version)
            else -> TargetApp.Patchable(version)
        }
    }
}
