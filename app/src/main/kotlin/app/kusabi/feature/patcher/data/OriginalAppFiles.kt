package app.kusabi.feature.patcher.data

import java.io.File
import java.io.IOException

internal class OriginalAppFiles(filesDir: File) {
    private val original = filesDir.resolve("original")
    private val temporary = filesDir.resolve("original.tmp")
    private val previous = filesDir.resolve("original.old")

    // A process killed between the two renames leaves the last complete copy here.
    val current: File
        get() = if (original.exists() || !previous.exists()) original else previous

    fun replace(write: (File) -> Unit): Boolean {
        try {
            if (!temporary.deleteRecursively() || !temporary.mkdir()) throw IOException("Cannot create $temporary")
            write(temporary)
            if (original.exists()) {
                if (!previous.deleteRecursively() || !original.renameTo(previous)) {
                    throw IOException("Cannot move $original")
                }
            }
            if (!temporary.renameTo(original)) {
                previous.renameTo(original)
                throw IOException("Cannot create $original")
            }
        } finally {
            temporary.deleteRecursively()
        }
        return previous.deleteRecursively()
    }

    fun delete() {
        for (directory in listOf(temporary, previous)) {
            if (!directory.deleteRecursively()) throw IOException("Cannot delete $directory")
        }
        if (original.exists() && !original.renameTo(temporary)) throw IOException("Cannot move $original")
        if (!temporary.deleteRecursively()) throw IOException("Cannot delete $temporary")
    }
}
