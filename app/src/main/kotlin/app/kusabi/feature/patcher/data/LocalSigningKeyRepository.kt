package app.kusabi.feature.patcher.data

import android.content.Context
import android.provider.DocumentsContract
import androidx.core.net.toUri
import app.kusabi.feature.patcher.domain.SigningKeyRepository
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class LocalSigningKeyRepository(context: Context) : SigningKeyRepository {
    private val resolver = context.contentResolver
    private val filesDir = context.filesDir
    private val key = signingKey(filesDir).keyStore

    override suspend fun exists(): Boolean = withContext(Dispatchers.IO) {
        Files.exists(key.toPath(), LinkOption.NOFOLLOW_LINKS)
    }

    override suspend fun backUp(uri: String) = creation.withLock {
        withContext(Dispatchers.IO) {
            val document = uri.toUri()
            var verified = false
            try {
                val bytes = key.readBytes()
                val output = resolver.openOutputStream(document, "wt") ?: throw IOException()
                output.use { it.write(bytes) }
                val input = resolver.openInputStream(document) ?: throw IOException()
                input.buffered().use {
                    for (byte in bytes) {
                        if (it.read() != byte.toUByte().toInt()) throw IOException()
                    }
                    if (it.read() != -1) throw IOException()
                }
                verified = true
            } finally {
                if (!verified) runCatching { DocumentsContract.deleteDocument(resolver, document) }
            }
        }
    }

    override suspend fun restore(uri: String) = creation.withLock {
        withContext(Dispatchers.IO) {
            restoreSigningKey(filesDir) { resolver.openInputStream(uri.toUri()) ?: throw IOException() }
        }
    }
}
