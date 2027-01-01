package app.kusabi.feature.patcher.data

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.XmlResourceParser
import android.content.res.loader.ResourcesLoader
import android.content.res.loader.ResourcesProvider
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.net.toUri
import app.kusabi.feature.patcher.domain.RejectedPatchFile
import app.kusabi.feature.patcher.domain.RejectedPatchFile.Reason
import app.kusabi.feature.patcher.domain.UnsupportedPatchVersion
import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.morphe.patcher.apk.ApkUtils
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

internal data class PatchInput(val base: File, val splits: List<File>)

internal class DownloadedPatchSource(
    private val context: Context,
    private val directory: File,
    private val signingKey: ApkUtils.KeyStoreDetails,
) {
    suspend fun read(uri: String, allowUnsupportedVersion: Boolean): PatchInput =
        read(allowUnsupportedVersion) { download(uri) }

    suspend fun readKept(directory: File, allowUnsupportedVersion: Boolean): PatchInput =
        read(allowUnsupportedVersion) {
            directory.listFiles()?.toList() ?: throw RejectedPatchFile(Reason.UNREADABLE)
        }

    private suspend fun download(uri: String): List<File> {
        // Left by a killed process.
        directory.deleteRecursively()
        if (!directory.mkdirs()) throw IOException("Cannot create input directory")
        val source = directory.resolve("base.apk")
        val stream = context.contentResolver.openInputStream(uri.toUri())
            ?: throw RejectedPatchFile(Reason.UNREADABLE)
        stream.use { it.copyWithinSpace(source, directory.usableSpace) }

        val files = ZipFile(source).use { zip ->
            when (val contents = patchFileContents(zip.entries().toList())) {
                PatchFileContents.SingleApk -> listOf(source)
                is PatchFileContents.Archive -> {
                    var remaining = directory.usableSpace
                    contents.apks.mapIndexed { index, entry ->
                        if (entry.size > remaining) throw RejectedPatchFile(Reason.NOT_ENOUGH_SPACE)
                        directory.resolve("part-$index.apk").also { file ->
                            remaining -= zip.getInputStream(entry).use { it.copyWithinSpace(file, remaining) }
                        }
                    }
                }
            }
        }
        if (source !in files) source.delete()
        return files
    }

    private suspend fun read(allowUnsupportedVersion: Boolean, files: suspend () -> List<File>): PatchInput = try {
        validate(files(), allowUnsupportedVersion)
    } catch (e: IOException) {
        throw RejectedPatchFile(Reason.UNREADABLE, e)
    } catch (e: SecurityException) {
        throw RejectedPatchFile(Reason.UNREADABLE, e)
    } catch (e: XmlPullParserException) {
        throw RejectedPatchFile(Reason.UNREADABLE, e)
    }

    private suspend fun validate(files: List<File>, allowUnsupportedVersion: Boolean): PatchInput {
        val manifests = files.associateWith { apk ->
            currentCoroutineContext().ensureActive()
            val manifest = readManifest(apk)
            if (manifest.minSdkVersion > Build.VERSION.SDK_INT) throw RejectedPatchFile(Reason.ANDROID_TOO_OLD)
            val certificates = ApkUtils.verifiedSigningCertificates(apk, Build.VERSION.SDK_INT)
                ?: throw RejectedPatchFile(Reason.UNREADABLE)
            if (certificates.none { isLineCertificate(it.encoded) }) throw RejectedPatchFile(Reason.NOT_ORIGINAL)
            manifest
        }
        val base = manifests.entries.singleOrNull { it.value.split.name == null }?.key
            ?: throw RejectedPatchFile(Reason.NO_BASE)
        val info = context.packageManager.getPackageArchiveInfo(base.path, PackageManager.GET_META_DATA)
            ?: throw RejectedPatchFile(Reason.UNREADABLE)
        if (info.packageName != TARGET_PACKAGE ||
            manifests.values.any { it.packageName != info.packageName || it.versionCode != info.longVersionCode }
        ) {
            throw RejectedPatchFile(Reason.MISMATCHED_APKS)
        }
        val installed = context.packageManager.findLine()
        val installedVersion = installed?.takeIf { !it.isOriginal() && it.isSignedByKusabi(signingKey) }
            ?.longVersionCode
        requireUpdateVersion(info.longVersionCode, installedVersion)
        val app = info.applicationInfo ?: throw RejectedPatchFile(Reason.UNREADABLE)
        if (app.minSdkVersion > Build.VERSION.SDK_INT) throw RejectedPatchFile(Reason.ANDROID_TOO_OLD)
        val splitsRequired = app.metaData?.getBoolean("com.android.vending.splits.required") == true
        val selected = selectSplits(manifests.values.map { it.split }, Build.SUPPORTED_ABIS.toList(), splitsRequired).toSet()
        val version = info.versionName.orEmpty()
        if (!allowUnsupportedVersion && !COMPATIBILITY_LINE.supports(version)) {
            throw UnsupportedPatchVersion(version)
        }
        return PatchInput(base, files.filter { manifests.getValue(it).split.name in selected })
    }

    private data class Manifest(
        val packageName: String?,
        val versionCode: Long,
        val split: ApkSplitInfo,
        val minSdkVersion: Int,
    )

    private fun readManifest(apk: File): Manifest {
        // The signed split name matters because anyone can rename an archive entry.
        val resources = context.createConfigurationContext(Configuration()).resources
        return ParcelFileDescriptor.open(apk, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            ResourcesProvider.loadFromApk(descriptor).use { provider ->
                val loader = ResourcesLoader().apply { addProvider(provider) }
                try {
                    resources.addLoaders(loader)
                    resources.assets.openXmlResourceParser(APK_MANIFEST).use { xml ->
                        var event = xml.next()
                        while (event != XmlPullParser.START_TAG && event != XmlPullParser.END_DOCUMENT) event = xml.next()
                        if (xml.name != "manifest") throw RejectedPatchFile(Reason.UNREADABLE)
                        val namespace = "http://schemas.android.com/apk/res/android"
                        val major = xml.getAttributeIntValue(namespace, "versionCodeMajor", 0).toLong()
                        val minor = xml.getAttributeIntValue(namespace, "versionCode", 0).toLong()
                        fun splitTypes(attribute: String) = xml.getAttributeValue(namespace, attribute)
                            .orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                        Manifest(
                            xml.getAttributeValue(null, "package"),
                            (major shl 32) or (minor and 0xffffffffL),
                            ApkSplitInfo(
                                name = xml.getAttributeValue(null, "split")?.takeIf { it.isNotEmpty() },
                                requiredTypes = splitTypes("requiredSplitTypes"),
                                types = splitTypes("splitTypes"),
                                isRequired = xml.getAttributeBooleanValue(namespace, "isSplitRequired", false),
                            ),
                            readMinSdkVersion(xml, namespace),
                        )
                    }
                } finally {
                    resources.removeLoaders(loader)
                    loader.removeProvider(provider)
                }
            }
        }
    }

    private fun readMinSdkVersion(xml: XmlResourceParser, namespace: String): Int {
        // PackageManager can refuse to parse an APK that needs a newer Android version.
        var event = xml.next()
        while (event != XmlPullParser.END_DOCUMENT && !(event == XmlPullParser.END_TAG && xml.depth == 1)) {
            if (event == XmlPullParser.START_TAG && xml.depth == 2 && xml.name == "uses-sdk") {
                return xml.getAttributeIntValue(namespace, "minSdkVersion", 1)
            }
            event = xml.next()
        }
        return 1
    }

    private suspend fun InputStream.copyWithinSpace(destination: File, limit: Long): Long {
        var size = 0L
        destination.outputStream().use { output ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = read(buffer)
                if (read == -1) break
                size += read
                if (size > limit) throw RejectedPatchFile(Reason.NOT_ENOUGH_SPACE)
                output.write(buffer, 0, read)
            }
        }
        return size
    }
}
