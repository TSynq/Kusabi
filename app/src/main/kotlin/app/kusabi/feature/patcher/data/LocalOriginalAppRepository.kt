package app.kusabi.feature.patcher.data

import android.content.Context
import android.util.Log
import app.kusabi.feature.patcher.domain.KeptOriginal
import app.kusabi.feature.patcher.domain.OriginalAppRepository
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class LocalOriginalAppRepository(private val context: Context) : OriginalAppRepository {
    private val preferences = context.getSharedPreferences("patcher", Context.MODE_PRIVATE)
    private val files = OriginalAppFiles(context.filesDir)

    override fun isKeeping() = preferences.getBoolean("keep_original", true)

    override suspend fun kept(): KeptOriginal? = creation.withLock {
        withContext(Dispatchers.IO) {
            if (!isKeeping()) return@withContext null
            try {
                val directory = files.current
                val apks = directory.listFiles() ?: return@withContext null
                if (apks.any { !it.isFile || !it.canRead() }) return@withContext null
                val base = apks.singleOrNull { it.name == "base.apk" } ?: return@withContext null
                val info = context.packageManager.getPackageArchiveInfo(base.path, 0) ?: return@withContext null
                KeptOriginal(info.versionName.orEmpty(), apks.sumOf { it.length() })
            } catch (_: SecurityException) {
                null
            }
        }
    }

    override suspend fun setKeeping(keep: Boolean) = creation.withLock {
        withContext(Dispatchers.IO) {
            if (!keep) files.delete()
            preferences.edit().putBoolean("keep_original", keep).apply()
        }
    }

    // The patcher holds creation while using the original.
    internal val directory: File
        get() = files.current

    internal suspend fun keep(input: PatchInput, move: Boolean, signedApkSizes: List<Long>) {
        val coroutine = currentCoroutineContext()
        val apks = listOf(input.base) + input.splits
        val copyBytes = if (move) 0L else apks.sumOf { it.length() }
        requireInstallSpace(context.filesDir.usableSpace - copyBytes, signedApkSizes)
        val removedPrevious = files.replace { temporary ->
            apks.forEachIndexed { index, apk ->
                coroutine.ensureActive()
                val name = if (index == 0) "base.apk" else "split-$index.apk"
                val destination = temporary.resolve(name)
                if (move) {
                    if (!apk.renameTo(destination)) throw IOException("Cannot move $apk")
                } else {
                    apk.copyTo(destination)
                }
            }
            requireInstallSpace(temporary.usableSpace, signedApkSizes)
            coroutine.ensureActive()
        }
        if (!removedPrevious) Log.w("Kusabi", "Could not remove the previous kept LINE")
    }
}
