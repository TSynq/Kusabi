package app.kusabi.feature.patcher

import androidx.test.platform.app.InstrumentationRegistry
import app.kusabi.feature.patcher.data.LocalOriginalAppRepository
import app.kusabi.feature.patcher.data.LocalPatchedAppRepository
import app.kusabi.feature.patcher.domain.LinePatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking

/** Checks that this device has enough memory. Needs an original, supported LINE and does not change it. */
class CreatePatchedAppTest {
    @Test
    fun createsPatchedApp() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = LocalPatchedAppRepository(context, LocalOriginalAppRepository(context))
        assertNull(repository.readyPatches(), "A patched copy is already waiting to be installed")
        val selected = LinePatch.entries.toSet()
        try {
            repository.create(selected) { }
            assertEquals(selected, repository.readyPatches())
        } finally {
            repository.discard()
        }
    }
}
