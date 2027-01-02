package app.kusabi.feature.patcher.data

import android.app.ActivityManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import app.kusabi.feature.patcher.domain.LinePatch
import app.kusabi.feature.patcher.domain.PatchProgress
import app.kusabi.feature.patcher.domain.PatchSource
import app.kusabi.feature.patcher.domain.PatchStep
import app.kusabi.feature.patcher.domain.PatchedAppRepository
import app.kusabi.feature.patcher.domain.RejectedPatchFile
import app.kusabi.feature.patcher.domain.RejectedPatchFile.Reason
import app.kusabi.feature.patcher.domain.UnsupportedPatchVersion
import app.kusabi.patches.line.COMPATIBILITY_LINE
import app.kusabi.patches.line.account.useMicroGPatch
import app.kusabi.patches.line.ads.hideAlbumAdsPatch
import app.kusabi.patches.line.ads.hideChatListAdsPatch
import app.kusabi.patches.line.ads.hideChatRoomAdsPatch
import app.kusabi.patches.line.ads.hideHomeAdsPatch
import app.kusabi.patches.line.ads.hideNoteAdsPatch
import app.kusabi.patches.line.ads.hideOpenChatAdsPatch
import app.kusabi.patches.line.ads.hidePremiumPromotionsPatch
import app.kusabi.patches.line.ads.hideWalletAdsPatch
import app.kusabi.patches.line.privacy.keepUnsentMessagesPatch
import app.kusabi.patches.line.privacy.openLinksInBrowserPatch
import app.kusabi.patches.line.privacy.readWithoutReceiptsPatch
import app.kusabi.patches.line.privacy.removeLinkTrackingPatch
import app.kusabi.patches.line.privacy.stopUsageTrackingPatch
import app.kusabi.patches.line.screen.hideAiButtonsPatch
import app.kusabi.patches.line.screen.hideAiTalkSuggestionsPatch
import app.kusabi.patches.line.screen.hideMiniAppTabPatch
import app.kusabi.patches.line.screen.hideNewsTabPatch
import app.kusabi.patches.line.screen.hideShoppingTabPatch
import app.kusabi.patches.line.screen.hideTabLabelsPatch
import app.kusabi.patches.line.screen.hideHomeServicesPatch
import app.kusabi.patches.line.screen.hideHomeRecommendationsPatch
import app.kusabi.patches.line.screen.hideHomeBirthdaysPatch
import app.kusabi.patches.line.screen.legacyHomePatch
import app.kusabi.patches.line.screen.hideRecommendedAccountsPatch
import app.kusabi.patches.line.screen.hideSearchPromotionsPatch
import app.kusabi.patches.line.screen.hideWalletTabPatch
import app.morphe.patcher.Patcher
import app.morphe.patcher.PatcherConfig
import app.morphe.patcher.apk.ApkUtils
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val ACTION_INSTALL_STATUS = "app.kusabi.INSTALL_STATUS"
private const val PATCH_LIST = "patches.txt"

private fun LinePatch.morphePatch() = when (this) {
    LinePatch.HIDE_CHAT_LIST_ADS -> hideChatListAdsPatch
    LinePatch.HIDE_HOME_ADS -> hideHomeAdsPatch
    LinePatch.HIDE_CHAT_ROOM_ADS -> hideChatRoomAdsPatch
    LinePatch.HIDE_ALBUM_ADS -> hideAlbumAdsPatch
    LinePatch.HIDE_NOTE_ADS -> hideNoteAdsPatch
    LinePatch.HIDE_OPENCHAT_ADS -> hideOpenChatAdsPatch
    LinePatch.HIDE_WALLET_ADS -> hideWalletAdsPatch
    LinePatch.HIDE_PREMIUM_PROMOTIONS -> hidePremiumPromotionsPatch
    LinePatch.HIDE_NEWS_TAB -> hideNewsTabPatch
    LinePatch.HIDE_WALLET_TAB -> hideWalletTabPatch
    LinePatch.HIDE_SHOPPING_TAB -> hideShoppingTabPatch
    LinePatch.HIDE_MINI_APP_TAB -> hideMiniAppTabPatch
    LinePatch.HIDE_TAB_LABELS -> hideTabLabelsPatch
    LinePatch.HIDE_HOME_SERVICES -> hideHomeServicesPatch
    LinePatch.HIDE_HOME_RECOMMENDATIONS -> hideHomeRecommendationsPatch
    LinePatch.HIDE_HOME_BIRTHDAYS -> hideHomeBirthdaysPatch
    LinePatch.LEGACY_HOME -> legacyHomePatch
    LinePatch.HIDE_RECOMMENDED_ACCOUNTS -> hideRecommendedAccountsPatch
    LinePatch.HIDE_SEARCH_PROMOTIONS -> hideSearchPromotionsPatch
    LinePatch.HIDE_AI_BUTTONS -> hideAiButtonsPatch
    LinePatch.HIDE_AI_TALK_SUGGESTIONS -> hideAiTalkSuggestionsPatch
    LinePatch.OPEN_LINKS_IN_BROWSER -> openLinksInBrowserPatch
    LinePatch.REMOVE_LINK_TRACKING -> removeLinkTrackingPatch
    LinePatch.STOP_USAGE_TRACKING -> stopUsageTrackingPatch
    LinePatch.READ_WITHOUT_RECEIPTS -> readWithoutReceiptsPatch
    LinePatch.KEEP_UNSENT_MESSAGES -> keepUnsentMessagesPatch
    LinePatch.USE_MICROG -> useMicroGPatch
}

// Shared by all instances, because cancelled work of an old one can still be using the same files.
internal val creation = Mutex()

class LocalPatchedAppRepository(
    private val context: Context,
    private val originals: LocalOriginalAppRepository,
) : PatchedAppRepository {
    // Not in the cache, which Android can clear between removing the original and installing this.
    private val output = context.filesDir.resolve("patched")
    private val inputCache = context.cacheDir.resolve("patch-input")
    private val unfinished = context.filesDir.resolve("patched.tmp")
    private val patcherFiles = context.cacheDir.resolve("patcher")

    private val signingKey = signingKey(context.filesDir)

    override suspend fun readyPatches(): Set<LinePatch>? = creation.withLock {
        withContext(Dispatchers.IO) {
            if (!output.exists()) return@withContext null
            val list = output.resolve(PATCH_LIST)
            // Copies from before patch selection always included this patch.
            if (!list.exists()) return@withContext setOf(LinePatch.HIDE_CHAT_LIST_ADS)
            val names = list.readLines().toSet()
            LinePatch.entries.filter { it.name in names }.toSet()
        }
    }

    override fun canInstall() = context.packageManager.canRequestPackageInstalls()

    override suspend fun create(
        selectedPatches: Set<LinePatch>,
        source: PatchSource,
        allowUnsupportedVersion: Boolean,
        onProgress: (PatchProgress) -> Unit,
    ) {
        require(selectedPatches.isNotEmpty())
        creation.withLock {
            try {
                val input = withContext(Dispatchers.IO) {
                    check(!output.exists())
                    val downloaded = DownloadedPatchSource(context, inputCache, signingKey)
                    when (source) {
                        PatchSource.Installed -> installedInput(allowUnsupportedVersion)
                        PatchSource.Kept -> downloaded.readKept(originals.directory, allowUnsupportedVersion)
                        is PatchSource.File -> downloaded.read(source.uri, allowUnsupportedVersion)
                    }
                }
                val signedApkSizes = patch(input, selectedPatches, onProgress)
                if (source != PatchSource.Kept) withContext(Dispatchers.IO) {
                    try {
                        if (originals.isKeeping()) originals.keep(input, source is PatchSource.File, signedApkSizes)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        Log.w("Kusabi", "Could not keep the original LINE", e)
                    }
                }
            } finally {
                if (source is PatchSource.File) withContext(Dispatchers.IO + NonCancellable) {
                    inputCache.deleteRecursively()
                }
            }
        }
    }

    private fun installedInput(allowUnsupportedVersion: Boolean): PatchInput {
        val info = context.packageManager.getPackageInfo(TARGET_PACKAGE, PackageManager.GET_SIGNING_CERTIFICATES)
        if (!info.isOriginal()) throw RejectedPatchFile(Reason.NOT_ORIGINAL)
        val app = info.applicationInfo ?: throw RejectedPatchFile(Reason.UNREADABLE)
        val version = info.versionName.orEmpty()
        if (!allowUnsupportedVersion && !COMPATIBILITY_LINE.supports(version)) {
            throw UnsupportedPatchVersion(version)
        }
        return PatchInput(File(app.sourceDir), app.splitSourceDirs.orEmpty().map(::File))
    }

    private suspend fun patch(
        input: PatchInput,
        selectedPatches: Set<LinePatch>,
        onProgress: (PatchProgress) -> Unit,
    ) = withContext(Dispatchers.Default) {
        onProgress(PatchProgress(PatchStep.PATCHING, 0))
        unfinished.deleteRecursively()
        if (!unfinished.mkdirs()) throw IOException("Cannot create $unfinished")
        try {
            val selected = selectedPatches.map { it.morphePatch() }.toSet()
            val remaining = selected.toMutableSet()
            fun report(step: PatchStep) = onProgress(PatchProgress(step, selected.size - remaining.size))
            val patchedBase = patcherFiles.resolveSibling("patched-base.apk")
            try {
                // Without a version, one change to the manifest makes the patcher decode all of LINE's resources.
                val config = PatcherConfig(input.base, patcherFiles, targetPatcherVersion = "2.0.0")
                Patcher(config).use { patcher ->
                    patcher += selected
                    patcher().collect { result ->
                        result.exception?.let { throw it }
                        if (remaining.remove(result.patch)) report(PatchStep.PATCHING)
                    }
                    report(PatchStep.WRITING)
                    patcher.writeApk(patchedBase)
                }

                report(PatchStep.SIGNING)
                // Android only installs the files together if all of them have the same signature.
                sign(patchedBase, input.base.name)
            } finally {
                patchedBase.delete()
                patcherFiles.deleteRecursively()
            }
            input.splits.forEach {
                ensureActive()
                // Installed APKs can be read-only, and the signer keeps that on the copy it has to write to.
                val writable = patcherFiles.resolveSibling("split.apk")
                try {
                    it.copyTo(writable, overwrite = true)
                    sign(writable, it.name)
                } finally {
                    writable.delete()
                }
            }
            val signedApkSizes = (unfinished.listFiles() ?: throw IOException("Cannot read $unfinished"))
                .map { it.length() }
            unfinished.resolve(PATCH_LIST).writeText(selectedPatches.joinToString("\n") { it.name })
            requireInstallSpace(unfinished.usableSpace, signedApkSizes)
            ensureActive()
            if (!unfinished.renameTo(output)) throw IOException("Cannot create $output")
            signedApkSizes
        } finally {
            unfinished.deleteRecursively()
        }
    }

    private fun sign(apk: File, name: String) =
        ApkUtils.signApk(apk, unfinished.resolve(name), signingKey.alias, signingKey)

    override suspend fun install(): Boolean = creation.withLock {
        withContext(Dispatchers.IO) { installCopy() }
    }

    override suspend fun discard() {
        creation.withLock {
            withContext<Unit>(Dispatchers.IO) {
                if (!removeCopy()) throw IOException("Cannot delete $unfinished")
            }
        }
    }

    private fun removeCopy(): Boolean {
        if (!output.exists()) return true
        // A killed process can leave the temporary directory behind.
        unfinished.deleteRecursively()
        if (!output.renameTo(unfinished)) throw IOException("Cannot move $output")
        return unfinished.deleteRecursively()
    }

    private suspend fun installCopy(): Boolean {
        val installer = context.packageManager.packageInstaller
        // Left by a killed process. One that cannot be removed must not block installing.
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(TARGET_PACKAGE)

        val statuses = Channel<Intent>(Channel.UNLIMITED)
        val sessionId = installer.createSession(params)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) == sessionId) statuses.trySend(intent)
            }
        }
        var registered = false
        return try {
            ContextCompat.registerReceiver(
                context, receiver, IntentFilter(ACTION_INSTALL_STATUS), ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            registered = true
            installer.openSession(sessionId).use { session ->
                output.listFiles().orEmpty().filter { it.name != PATCH_LIST }.forEach { apk ->
                    session.openWrite(apk.name, 0, apk.length()).use { out ->
                        apk.inputStream().use { it.copyTo(out) }
                        session.fsync(out)
                    }
                }
                val status = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    Intent(ACTION_INSTALL_STATUS).setPackage(context.packageName),
                    // Mutable, because Android adds the status to it.
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                currentCoroutineContext().ensureActive()
                session.commit(status.intentSender)
            }
            val installed = awaitInstalled(statuses)
            if (installed) removeCopy()
            installed
        } finally {
            // Fails if the session is already finished.
            runCatching { installer.abandonSession(sessionId) }
            if (registered) context.unregisterReceiver(receiver)
        }
    }

    private suspend fun awaitInstalled(statuses: Channel<Intent>): Boolean {
        for (intent in statuses) {
            when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_SUCCESS -> return true
                PackageInstaller.STATUS_FAILURE_ABORTED -> return false
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)!!
                    val process = ActivityManager.RunningAppProcessInfo()
                    ActivityManager.getMyMemoryState(process)
                    while (process.importance > ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) {
                        delay(100)
                        ActivityManager.getMyMemoryState(process)
                    }
                    currentCoroutineContext().ensureActive()
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                else -> throw IOException(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
            }
        }
        return false
    }
}
