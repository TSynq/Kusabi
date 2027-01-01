package app.kusabi.feature.patcher

import androidx.test.platform.app.InstrumentationRegistry
import app.kusabi.feature.patcher.data.LocalPatchedAppRepository
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** Checks that this device has enough memory. Needs an original, supported LINE and does not change it. */
class CreatePatchedAppTest {
    @Test
    fun createsPatchedApp() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = LocalPatchedAppRepository(context)
        assertFalse(repository.exists(), "A patched copy is already waiting to be installed")
        try {
            repository.create { }
            assertTrue(repository.exists())
        } finally {
            context.filesDir.resolve("patched").deleteRecursively()
        }
    }
}
