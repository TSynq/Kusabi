package app.kusabi.feature.patcher.presentation

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kusabi.feature.patcher.domain.InvalidSigningKeyBackup
import app.kusabi.feature.patcher.domain.LinePatch
import app.kusabi.feature.patcher.domain.PatchSelectionRepository
import app.kusabi.feature.patcher.domain.PatchStep
import app.kusabi.feature.patcher.domain.PatchedAppRepository
import app.kusabi.feature.patcher.domain.RejectedPatchFile
import app.kusabi.feature.patcher.domain.SigningKeyRepository
import app.kusabi.feature.patcher.domain.TargetApp
import app.kusabi.feature.patcher.domain.TargetAppRepository
import app.kusabi.feature.patcher.domain.UnsupportedPatchVersion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PatcherUiState(
    val supportedVersions: List<String>,
    val selectedPatches: Set<LinePatch>,
    /** Null until it is known. */
    val target: TargetApp? = null,
    /** A patched copy is waiting to be installed. */
    val isPatchedReady: Boolean = false,
    val canInstall: Boolean = false,
    val work: Work? = null,
    val donePatches: Int = 0,
    val error: Failure? = null,
    val versionWarning: VersionWarning? = null,
    val showDiscardConfirmation: Boolean = false,
    val uninstallWarningOpen: Boolean = false,
    val hasSigningKey: Boolean = false,
    val signingKeySuccess: SigningKeyAction? = null,
) {
    enum class Work {
        CHECKING_FILE, PATCHING, WRITING, SIGNING, INSTALLING, DISCARDING, BACKING_UP_KEY, RESTORING_KEY;

        val isKeyWork: Boolean
            get() = this == BACKING_UP_KEY || this == RESTORING_KEY
    }

    enum class SigningKeyAction { SAVE, RESTORE }

    data class VersionWarning(val version: String, val fileUri: String? = null)

    sealed interface Failure {
        data class File(val reason: RejectedPatchFile.Reason) : Failure
        data object InvalidBackup : Failure
        data object SigningKey : Failure
        data class Other(val message: String) : Failure
    }

    internal val canHandleSigningKeyFile: Boolean
        get() = work == null && versionWarning == null && !showDiscardConfirmation

    val signingKeyAction: SigningKeyAction?
        get() = when {
            target == null || !canHandleSigningKeyFile -> null
            hasSigningKey -> SigningKeyAction.SAVE
            else -> SigningKeyAction.RESTORE
        }

    val canTogglePatches: Boolean
        get() = target != null && work == null && versionWarning == null && !isPatchedReady

    val showFileOption: Boolean
        get() = canTogglePatches

    val showInstalledSource: Boolean
        get() = canTogglePatches && (target is TargetApp.Patchable || target is TargetApp.Unsupported)

    val canChooseFile: Boolean
        get() = showFileOption && selectedPatches.isNotEmpty()

    val skipsUninstall: Boolean
        get() = target == TargetApp.NotInstalled || target is TargetApp.Updatable

    val action: Action?
        get() = when {
            work != null || versionWarning != null || target == null -> null
            isPatchedReady && !canInstall -> Action.ALLOW_INSTALL
            isPatchedReady -> if (skipsUninstall) Action.INSTALL else Action.UNINSTALL_ORIGINAL
            showInstalledSource && selectedPatches.isNotEmpty() -> Action.PATCH
            else -> null
        }

    enum class Action { PATCH, ALLOW_INSTALL, UNINSTALL_ORIGINAL, INSTALL }

    val canDiscard: Boolean
        get() = action == Action.ALLOW_INSTALL || action == Action.UNINSTALL_ORIGINAL || action == Action.INSTALL

    /**
     * From what is reached to where the next report is expected. The shares follow measured times:
     * reading LINE before the first patch takes about half of the whole work.
     */
    val progress: ClosedFloatingPointRange<Float>?
        get() = when (work) {
            Work.CHECKING_FILE -> 0f..0.05f
            Work.PATCHING -> if (donePatches == 0) {
                0.05f..0.45f
            } else {
                val reached = 0.45f + 0.10f * donePatches / selectedPatches.size.coerceAtLeast(1)
                reached..reached
            }
            Work.WRITING -> 0.57f..0.77f
            Work.SIGNING -> 0.79f..0.98f
            else -> null
        }
}

sealed interface PatcherIntent {
    data object Refresh : PatcherIntent
    data object Patch : PatcherIntent
    data class TogglePatch(val patch: LinePatch) : PatcherIntent
    data class PatchFile(val uri: String) : PatcherIntent
    data class BackUpSigningKey(val uri: String) : PatcherIntent
    data class RestoreSigningKey(val uri: String) : PatcherIntent
    data object ConfirmUnsupportedVersion : PatcherIntent
    data object CancelUnsupportedVersion : PatcherIntent
    data object Install : PatcherIntent
    data object OpenUninstallWarning : PatcherIntent
    data object CloseUninstallWarning : PatcherIntent
    data object RequestDiscard : PatcherIntent
    data object CancelDiscard : PatcherIntent
    data object ConfirmDiscard : PatcherIntent
}

class PatcherViewModel(
    private val targetApps: TargetAppRepository,
    private val patchedApps: PatchedAppRepository,
    private val patchSelection: PatchSelectionRepository,
    private val signingKeys: SigningKeyRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(PatcherUiState(targetApps.supportedVersions, patchSelection.load()))
    val uiState: StateFlow<PatcherUiState> = _uiState.asStateFlow()

    private var refreshJob: Job? = null

    fun onIntent(intent: PatcherIntent) {
        when (intent) {
            PatcherIntent.Refresh -> {
                // An older result must not replace a newer one.
                if (_uiState.value.work == null) {
                    refreshJob?.cancel()
                    refreshJob = viewModelScope.launch { refresh() }
                }
            }
            PatcherIntent.Patch -> if (_uiState.value.action == PatcherUiState.Action.PATCH) {
                val unsupported = _uiState.value.target as? TargetApp.Unsupported
                if (unsupported == null) {
                    patch(null)
                } else {
                    _uiState.update {
                        it.copy(versionWarning = PatcherUiState.VersionWarning(unsupported.version), error = null)
                    }
                }
            }
            PatcherIntent.ConfirmUnsupportedVersion -> _uiState.value.versionWarning?.let {
                patch(it.fileUri, allowUnsupportedVersion = true)
            }
            PatcherIntent.CancelUnsupportedVersion -> _uiState.update { it.copy(versionWarning = null) }
            is PatcherIntent.TogglePatch -> {
                val state = _uiState.value
                if (state.canTogglePatches) {
                    val selected = if (intent.patch in state.selectedPatches) state.selectedPatches - intent.patch
                    else state.selectedPatches + intent.patch
                    patchSelection.save(selected)
                    _uiState.update { it.copy(selectedPatches = selected) }
                }
            }
            is PatcherIntent.PatchFile -> {
                val state = _uiState.value
                if (state.target == null && state.selectedPatches.isNotEmpty()) {
                    viewModelScope.launch {
                        refresh()
                        patchFile(intent.uri)
                    }
                } else {
                    patchFile(intent.uri)
                }
            }
            is PatcherIntent.BackUpSigningKey -> signingKeyFile(PatcherUiState.SigningKeyAction.SAVE, intent.uri)
            is PatcherIntent.RestoreSigningKey -> signingKeyFile(PatcherUiState.SigningKeyAction.RESTORE, intent.uri)
            PatcherIntent.Install -> if (_uiState.value.action == PatcherUiState.Action.INSTALL &&
                !_uiState.value.showDiscardConfirmation
            ) {
                work(PatcherUiState.Work.INSTALLING) { patchedApps.install() }
            }
            PatcherIntent.OpenUninstallWarning -> _uiState.update {
                it.copy(uninstallWarningOpen = it.action == PatcherUiState.Action.UNINSTALL_ORIGINAL)
            }
            PatcherIntent.CloseUninstallWarning -> _uiState.update { it.copy(uninstallWarningOpen = false) }
            PatcherIntent.RequestDiscard -> if (_uiState.value.canDiscard) {
                _uiState.update { it.copy(showDiscardConfirmation = true) }
            }
            PatcherIntent.CancelDiscard -> _uiState.update { it.copy(showDiscardConfirmation = false) }
            PatcherIntent.ConfirmDiscard -> if (_uiState.value.let { it.showDiscardConfirmation && it.canDiscard }) {
                work(PatcherUiState.Work.DISCARDING) { patchedApps.discard() }
            }
        }
    }

    private fun patchFile(uri: String) {
        if (_uiState.value.canChooseFile) patch(uri)
    }

    private fun signingKeyFile(action: PatcherUiState.SigningKeyAction, uri: String) {
        val state = _uiState.value
        // A picker result can arrive before the first refresh after process recreation.
        if (!state.canHandleSigningKeyFile || (state.target != null && state.signingKeyAction != action)) return
        val first = when (action) {
            PatcherUiState.SigningKeyAction.SAVE -> PatcherUiState.Work.BACKING_UP_KEY
            PatcherUiState.SigningKeyAction.RESTORE -> PatcherUiState.Work.RESTORING_KEY
        }
        work(first, signingKeyAction = action) {
            when (action) {
                PatcherUiState.SigningKeyAction.SAVE -> signingKeys.backUp(uri)
                PatcherUiState.SigningKeyAction.RESTORE -> signingKeys.restore(uri)
            }
        }
    }

    private fun patch(uri: String?, allowUnsupportedVersion: Boolean = false) {
        val selected = _uiState.value.selectedPatches
        work(
            if (uri == null) PatcherUiState.Work.PATCHING else PatcherUiState.Work.CHECKING_FILE,
            fileUri = uri,
        ) {
            patchedApps.create(selected, uri, allowUnsupportedVersion) { progress ->
                val work = when (progress.step) {
                    PatchStep.PATCHING -> PatcherUiState.Work.PATCHING
                    PatchStep.WRITING -> PatcherUiState.Work.WRITING
                    PatchStep.SIGNING -> PatcherUiState.Work.SIGNING
                }
                _uiState.update { it.copy(work = work, donePatches = progress.donePatches) }
            }
        }
    }

    private suspend fun refresh() {
        val target = targetApps.find()
        val readyPatches = patchedApps.readyPatches()
        val isPatchedReady = readyPatches != null
        val canInstall = isPatchedReady && patchedApps.canInstall()
        val selectedPatches = readyPatches ?: patchSelection.load()
        val hasSigningKey = signingKeys.exists()
        _uiState.update { state ->
            val warning = state.versionWarning?.takeUnless {
                isPatchedReady || selectedPatches.isEmpty() ||
                    (it.fileUri == null && target != TargetApp.Unsupported(it.version))
            }
            val refreshed = state.copy(
                target = target, isPatchedReady = isPatchedReady, canInstall = canInstall, versionWarning = warning,
                selectedPatches = selectedPatches, hasSigningKey = hasSigningKey,
            )
            refreshed.copy(
                showDiscardConfirmation = refreshed.showDiscardConfirmation && refreshed.canDiscard,
                uninstallWarningOpen = refreshed.uninstallWarningOpen &&
                    refreshed.action == PatcherUiState.Action.UNINSTALL_ORIGINAL,
            )
        }
    }

    private fun work(
        first: PatcherUiState.Work,
        fileUri: String? = null,
        signingKeyAction: PatcherUiState.SigningKeyAction? = null,
        block: suspend () -> Unit,
    ) {
        refreshJob?.cancel()
        _uiState.update {
            it.copy(
                work = first, donePatches = 0, error = null, versionWarning = null,
                showDiscardConfirmation = false, signingKeySuccess = null,
            )
        }
        viewModelScope.launch {
            var warning: PatcherUiState.VersionWarning? = null
            val error = try {
                block()
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: UnsupportedPatchVersion) {
                warning = PatcherUiState.VersionWarning(e.version, fileUri)
                null
            } catch (e: RejectedPatchFile) {
                PatcherUiState.Failure.File(e.reason)
            } catch (_: InvalidSigningKeyBackup) {
                PatcherUiState.Failure.InvalidBackup
            } catch (e: Throwable) {
                if (signingKeyAction != null) {
                    // The message can contain the location of the backup.
                    Log.e("Kusabi", "$first failed: ${e.javaClass.name}")
                    PatcherUiState.Failure.SigningKey
                } else {
                    // Throwable, because running out of memory is the most likely failure and is an Error.
                    Log.e("Kusabi", "$first failed", e)
                    PatcherUiState.Failure.Other(e.message ?: e.toString())
                }
            }
            refresh()
            _uiState.update {
                val finished = it.copy(
                    work = null, error = error, versionWarning = warning,
                    signingKeySuccess = signingKeyAction.takeIf { error == null },
                )
                val created = first == PatcherUiState.Work.CHECKING_FILE || first == PatcherUiState.Work.PATCHING
                finished.copy(
                    uninstallWarningOpen = created && error == null &&
                        finished.action == PatcherUiState.Action.UNINSTALL_ORIGINAL,
                )
            }
        }
    }
}
