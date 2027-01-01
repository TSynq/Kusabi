package app.kusabi.feature.patcher.data

import android.content.pm.PackageInfo
import app.morphe.patcher.apk.ApkUtils
import java.io.File

// shortcut: the key only exists in this app, add a backup before users need to reinstall Kusabi
internal fun signingKey(filesDir: File) = ApkUtils.KeyStoreDetails(
    keyStore = filesDir.resolve("signing.keystore"),
    alias = "kusabi",
    password = "kusabi",
)

internal fun PackageInfo.isSignedByKusabi(key: ApkUtils.KeyStoreDetails): Boolean {
    val signer = signingInfo?.apkContentsSigners?.singleOrNull() ?: return false
    val certificate = try {
        // Use Morphe's read-only loader so the format and provider match signing.
        ApkUtils.readKeyStore(key).getCertificate(key.alias)?.encoded
    } catch (_: Exception) {
        return false
    }
    return certificate != null && signer.toByteArray().contentEquals(certificate)
}
