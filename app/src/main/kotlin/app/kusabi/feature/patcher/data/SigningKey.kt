package app.kusabi.feature.patcher.data

import android.content.pm.PackageInfo
import app.kusabi.feature.patcher.domain.InvalidSigningKeyBackup
import app.morphe.patcher.apk.ApkUtils
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.KeyStore

internal fun signingKey(filesDir: File) = signingKeyDetails(filesDir.resolve("signing.keystore"))

private fun signingKeyDetails(file: File) = ApkUtils.KeyStoreDetails(
    keyStore = file,
    alias = "kusabi",
    password = "kusabi",
)

private const val MAX_BACKUP_BYTES = 1024 * 1024

internal fun restoreSigningKey(filesDir: File, openBackup: () -> InputStream) {
    val key = signingKey(filesDir).keyStore.toPath()
    check(!Files.exists(key, LinkOption.NOFOLLOW_LINKS))
    val temporary = File.createTempFile("signing-", ".tmp", filesDir)
    try {
        openBackup().use { input ->
            temporary.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var remaining = MAX_BACKUP_BYTES
                while (remaining > 0) {
                    val count = input.read(buffer, 0, minOf(buffer.size, remaining))
                    if (count == -1) break
                    output.write(buffer, 0, count)
                    remaining -= count
                }
                if (remaining == 0 && input.read() != -1) throw InvalidSigningKeyBackup()
            }
        }
        val details = signingKeyDetails(temporary)
        if (!isValidSigningKey(details)) throw InvalidSigningKeyBackup()
        // Fails if a key exists. Android does not let apps create hard links, so callers hold the creation lock.
        Files.move(temporary.toPath(), key)
    } finally {
        Files.deleteIfExists(temporary.toPath())
    }
}

private fun isValidSigningKey(details: ApkUtils.KeyStoreDetails): Boolean = try {
    val store = ApkUtils.readKeyStore(details)
    val entry = store.getEntry(details.alias, KeyStore.PasswordProtection(details.password.toCharArray()))
    entry is KeyStore.PrivateKeyEntry && store.getCertificate(details.alias) != null
} catch (_: Exception) {
    false
}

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
