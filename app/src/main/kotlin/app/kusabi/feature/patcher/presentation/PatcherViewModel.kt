package app.kusabi.feature.patcher.presentation

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kusabi.feature.patcher.domain.PatchStep
import app.kusabi.feature.patcher.domain.PatchedAppRepository
import app.kusabi.feature.patcher.domain.RejectedPatchFile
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
    /** Null until it is known. */
    val target: TargetApp? = null,
    /** A patched copy is waiting to be installed. */
    val isPatchedReady: Boolean = false,
    val canInstall: Boolean = false,
    val work: Work? = null,
    val error: Failure? = null,
    val versionWarning: VersionWarning? = null,
    val showDiscardConfirmation: Boolean = false,
) {
    enum class Work { CHECKING_FILE, PATCHING, SIGNING, INSTALLING, DISCARDING }

    enum class Step { COPY, UNINSTALL, INSTALL }

    data class VersionWarning(val version: String, val fileUri: String? = null)

    sealed interface Failure {
        data class File(val reason: RejectedPatchFile.Reason) : Failure
        data class Other(val message: String) : Failure
    }

    val canChooseFile: Boolean
        get() = work == null && versionWarning == null && !isPatchedReady && when (target) {
            TargetApp.NotInstalled, is TargetApp.Patchable, is TargetApp.Unsupported -> true
            null, is TargetApp.Modified -> false
        }

    val action: Action?
        get() = when {
            work != null || versionWarning != null || target == null -> null
            target is TargetApp.Modified -> null
            isPatchedReady && !canInstall -> Action.ALLOW_INSTALL
            isPatchedReady -> if (target == TargetApp.NotInstalled) Action.INSTALL else Action.UNINSTALL_ORIGINAL
            target is TargetApp.Patchable || target is TargetApp.Unsupported -> Action.PATCH
            else -> null
        }

    enum class Action { PATCH, ALLOW_INSTALL, UNINSTALL_ORIGINAL, INSTALL }

    val canDiscard: Boolean
        get() = action == Action.ALLOW_INSTALL || action == Action.UNINSTALL_ORIGINAL || action == Action.INSTALL

    val currentStep: Step?
        get() = when {
            target == null || target is TargetApp.Modified -> null
            !isPatchedReady -> Step.COPY
            target == TargetApp.NotInstalled -> Step.INSTALL
            else -> Step.UNINSTALL
        }

    fun isStepDone(step: Step): Boolean = when (step) {
        Step.COPY -> isPatchedReady || target is TargetApp.Modified
        Step.UNINSTALL -> target == TargetApp.NotInstalled || target is TargetApp.Modified
        Step.INSTALL -> target is TargetApp.Modified
    }
}

sealed interface PatcherIntent {
    data object Refresh : PatcherIntent
    data object Patch : PatcherIntent
    data class PatchFile(val uri: String) : PatcherIntent
    data object ConfirmUnsupportedVersion : PatcherIntent
    data object CancelUnsupportedVersion : PatcherIntent
    data object Install : PatcherIntent
    data object RequestDiscard : PatcherIntent
    data object CancelDiscard : PatcherIntent
    data object ConfirmDiscard : PatcherIntent
}

class PatcherViewModel(
    private val targetApps: TargetAppRepository,
    private val patchedApps: PatchedAppRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(PatcherUiState(targetApps.supportedVersions))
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
            is PatcherIntent.PatchFile -> {
                if (_uiState.value.target == null) {
                    viewModelScope.launch {
                        refresh()
                        patchFile(intent.uri)
                    }
                } else {
                    patchFile(intent.uri)
                }
            }
            PatcherIntent.Install -> if (_uiState.value.action == PatcherUiState.Action.INSTALL &&
                !_uiState.value.showDiscardConfirmation
            ) {
                work(PatcherUiState.Work.INSTALLING) { patchedApps.install() }
            }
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

    private fun patch(uri: String?, allowUnsupportedVersion: Boolean = false) = work(
        if (uri == null) PatcherUiState.Work.PATCHING else PatcherUiState.Work.CHECKING_FILE,
        fileUri = uri,
    ) {
        patchedApps.create(uri, allowUnsupportedVersion) { step ->
            val work = when (step) {
                PatchStep.PATCHING -> PatcherUiState.Work.PATCHING
                PatchStep.SIGNING -> PatcherUiState.Work.SIGNING
            }
            _uiState.update { it.copy(work = work) }
        }
    }

    private suspend fun refresh() {
        val target = targetApps.find()
        val isPatchedReady = patchedApps.exists()
        val canInstall = isPatchedReady && patchedApps.canInstall()
        _uiState.update { state ->
            val warning = state.versionWarning?.takeUnless {
                isPatchedReady || target is TargetApp.Modified ||
                    (it.fileUri == null && target != TargetApp.Unsupported(it.version))
            }
            val refreshed = state.copy(
                target = target, isPatchedReady = isPatchedReady, canInstall = canInstall, versionWarning = warning,
            )
            refreshed.copy(showDiscardConfirmation = refreshed.showDiscardConfirmation && refreshed.canDiscard)
        }
    }

    private fun work(first: PatcherUiState.Work, fileUri: String? = null, block: suspend () -> Unit) {
        refreshJob?.cancel()
        _uiState.update { it.copy(work = first, error = null, versionWarning = null, showDiscardConfirmation = false) }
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
            } catch (e: Throwable) {
                // Throwable, because running out of memory is the most likely failure and is an Error.
                Log.e("Kusabi", "$first failed", e)
                PatcherUiState.Failure.Other(e.message ?: e.toString())
            }
            refresh()
            _uiState.update { it.copy(work = null, error = error, versionWarning = warning) }
        }
    }
}
