package app.kusabi.patches.line

import app.kusabi.patches.line.ads.hideChatListAdsPatch
import app.morphe.patcher.Patcher
import app.morphe.patcher.PatcherConfig
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue

/**
 * Applies the patches to a real LINE base.apk, which cannot be part of this repository:
 * `./gradlew :patches:test -PlineApk=<base.apk>`. The unsigned result is written next to it.
 */
class ApplyPatchesTest {
    @Test
    fun `patches apply to LINE`() {
        val path = System.getProperty("lineApk")
        assumeTrue("No -PlineApk", path != null)
        val apk = File(path!!)
        val output = apk.resolveSibling("patched-unsigned.apk")

        // validate fails if a fingerprint matches more than one method
        val config = PatcherConfig(apk, apk.resolveSibling("patcher-tmp"), validate = true)
        Patcher(config).use { patcher ->
            patcher += setOf(hideChatListAdsPatch)
            runBlocking { patcher().collect { result -> result.exception?.let { throw it } } }
            patcher.writeApk(output)
        }
        assertTrue(output.length() > 0)
    }
}
