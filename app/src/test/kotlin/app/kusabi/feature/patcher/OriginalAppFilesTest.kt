package app.kusabi.feature.patcher

import app.kusabi.feature.patcher.data.OriginalAppFiles
import java.io.IOException
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OriginalAppFilesTest {
    @Test
    fun `replaces the old original only after writing succeeds`() {
        val directory = createTempDirectory().toFile()
        try {
            val files = OriginalAppFiles(directory)
            files.replace {
                it.resolve("base.apk").writeText("old base")
                it.resolve("split-1.apk").writeText("old split")
            }

            assertFailsWith<IOException> {
                files.replace {
                    it.resolve("base.apk").writeText("incomplete new copy")
                    throw IOException("Copy failed")
                }
            }
            assertEquals("old base", files.current.resolve("base.apk").readText())
            assertEquals("old split", files.current.resolve("split-1.apk").readText())
            assertEquals(listOf("original"), directory.list()?.toList())

            assertFailsWith<IOException> {
                files.replace { it.delete() }
            }
            assertEquals("old base", files.current.resolve("base.apk").readText())
            assertEquals(listOf("original"), directory.list()?.toList())

            files.replace { it.resolve("base.apk").writeText("new base") }
            assertEquals("new base", files.current.resolve("base.apk").readText())
            assertEquals(listOf("base.apk"), files.current.list()?.toList())
            assertEquals(listOf("original"), directory.list()?.toList())
        } finally {
            directory.deleteRecursively()
        }
    }
}
