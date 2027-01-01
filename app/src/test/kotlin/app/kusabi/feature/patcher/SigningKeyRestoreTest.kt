package app.kusabi.feature.patcher

import app.kusabi.feature.patcher.data.restoreSigningKey
import app.kusabi.feature.patcher.data.signingKey
import app.kusabi.feature.patcher.domain.InvalidSigningKeyBackup
import app.morphe.patcher.apk.ApkSigner
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.fail
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class SigningKeyRestoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val key get() = signingKey(folder.root)

    private fun backup(alias: String = key.alias, password: String = key.password): ByteArray {
        val pair = ApkSigner.newPrivateKeyCertificatePair("Test", Date(System.currentTimeMillis() + 86_400_000))
        return ByteArrayOutputStream().apply {
            ApkSigner.writeKeyStore(this, password, mapOf(alias to pair))
        }.toByteArray()
    }

    @Test
    fun `restores a valid key byte for byte and removes the temporary file`() {
        val bytes = backup()
        restoreSigningKey(folder.root) { bytes.inputStream() }

        assertContentEquals(bytes, key.keyStore.readBytes())
        assertEquals(listOf(key.keyStore), folder.root.listFiles()!!.toList())
    }

    @Test
    fun `invalid wrong-alias wrong-password and oversized backups leave no files`() {
        val invalidBackups = listOf(
            byteArrayOf(1, 2, 3),
            backup(alias = "other"),
            backup(password = "wrong-password"),
            ByteArray(1024 * 1024 + 1),
        )
        for (bytes in invalidBackups) {
            assertFailsWith<InvalidSigningKeyBackup> {
                restoreSigningKey(folder.root) { bytes.inputStream() }
            }
            assertEquals(emptyList(), folder.root.listFiles()!!.toList())
        }
    }

    @Test
    fun `unreadable backup leaves no files`() {
        assertFailsWith<IOException> {
            restoreSigningKey(folder.root) { throw IOException() }
        }
        assertEquals(emptyList(), folder.root.listFiles()!!.toList())
    }

    @Test
    fun `refuses an existing key before opening the backup`() {
        val existing = byteArrayOf(1, 2, 3)
        key.keyStore.writeBytes(existing)

        assertFailsWith<IllegalStateException> {
            restoreSigningKey(folder.root) { fail("Backup must stay unopened") }
        }
        assertContentEquals(existing, key.keyStore.readBytes())
        assertEquals(listOf(key.keyStore), folder.root.listFiles()!!.toList())
    }

    @Test
    fun `publishing the restore preserves a key that appears during the copy`() {
        val existing = byteArrayOf(1, 2, 3)
        val bytes = backup()
        assertFailsWith<FileAlreadyExistsException> {
            restoreSigningKey(folder.root) {
                key.keyStore.writeBytes(existing)
                bytes.inputStream()
            }
        }
        assertContentEquals(existing, key.keyStore.readBytes())
        assertEquals(listOf(key.keyStore), folder.root.listFiles()!!.toList())
    }
}
