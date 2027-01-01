package app.kusabi.feature.patcher

import app.kusabi.feature.patcher.domain.InvalidSigningKeyBackup
import app.kusabi.feature.patcher.domain.KeptOriginal
import app.kusabi.feature.patcher.domain.LinePatch
import app.kusabi.feature.patcher.domain.LinePatch.HIDE_CHAT_LIST_ADS
import app.kusabi.feature.patcher.domain.OriginalAppRepository
import app.kusabi.feature.patcher.domain.PatchSelectionRepository
import app.kusabi.feature.patcher.domain.PatchProgress
import app.kusabi.feature.patcher.domain.PatchSource
import app.kusabi.feature.patcher.domain.PatchStep
import app.kusabi.feature.patcher.domain.PatchedAppRepository
import app.kusabi.feature.patcher.domain.RejectedPatchFile
import app.kusabi.feature.patcher.domain.RejectedPatchFile.Reason
import app.kusabi.feature.patcher.domain.SigningKeyRepository
import app.kusabi.feature.patcher.domain.TargetApp
import app.kusabi.feature.patcher.domain.TargetAppRepository
import app.kusabi.feature.patcher.domain.UnsupportedPatchVersion
import app.kusabi.feature.patcher.presentation.PatcherIntent
import app.kusabi.feature.patcher.presentation.PatcherUiState.Action
import app.kusabi.feature.patcher.presentation.PatcherUiState.Failure
import app.kusabi.feature.patcher.presentation.PatcherUiState.SigningKeyAction
import app.kusabi.feature.patcher.presentation.PatcherUiState.VersionWarning
import app.kusabi.feature.patcher.presentation.PatcherUiState.Work
import app.kusabi.feature.patcher.presentation.PatcherViewModel
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class PatcherViewModelTest {
    private val defaultPatches = LinePatch.entries.filter { it.onByDefault }.toSet()
    private var savedSelection = defaultPatches
    private var copySelection = defaultPatches
    private var installed: TargetApp = TargetApp.Patchable("1")
    private var patched = false
    private var installAllowed = true
    private var failure: Throwable? = null
    private val receivedSources = mutableListOf<PatchSource>()
    private var receivedSelection: Set<LinePatch>? = null
    private val createAgreements = mutableListOf<Boolean>()
    private var workOnCreate: Work? = null
    private lateinit var reportProgress: (PatchProgress) -> Unit
    private var creationGate: CompletableDeferred<Unit>? = null
    private var installationGate: CompletableDeferred<Unit>? = null
    private var discardCalls = 0
    private var hasSigningKey = false
    private var signingKeyFailure: Throwable? = null
    private val signingKeyUris = mutableListOf<String>()
    private var signingKeyGate: CompletableDeferred<Unit>? = null
    private var keepsOriginal = true
    private var keptOriginal: KeptOriginal? = null
    private val keepingChanges = mutableListOf<Boolean>()

    private val viewModel: PatcherViewModel by lazy {
        PatcherViewModel(
            object : TargetAppRepository {
                override val supportedVersions = listOf("1", "1.1")

                override suspend fun find() = installed
            },
            object : PatchedAppRepository {
                override suspend fun readyPatches() = copySelection.takeIf { patched }

                override fun canInstall() = installAllowed

                override suspend fun create(
                    selectedPatches: Set<LinePatch>,
                    source: PatchSource,
                    allowUnsupportedVersion: Boolean,
                    onProgress: (PatchProgress) -> Unit,
                ) {
                    receivedSources += source
                    receivedSelection = selectedPatches
                    createAgreements += allowUnsupportedVersion
                    workOnCreate = state.work
                    reportProgress = onProgress
                    creationGate?.await()
                    failure?.let {
                        if (it !is UnsupportedPatchVersion || !allowUnsupportedVersion) throw it
                    }
                    copySelection = selectedPatches
                    patched = true
                }

                override suspend fun install(): Boolean {
                    installationGate?.await()
                    installed = TargetApp.Updatable("1")
                    patched = false
                    return true
                }

                override suspend fun discard() {
                    discardCalls++
                    patched = false
                }
            },
            object : PatchSelectionRepository {
                override fun load() = savedSelection

                override fun save(selected: Set<LinePatch>) {
                    savedSelection = selected
                }
            },
            object : SigningKeyRepository {
                override suspend fun exists() = hasSigningKey

                override suspend fun backUp(uri: String) {
                    signingKeyUris += uri
                    signingKeyGate?.await()
                    signingKeyFailure?.let { throw it }
                }

                override suspend fun restore(uri: String) {
                    signingKeyUris += uri
                    signingKeyFailure?.let { throw it }
                    hasSigningKey = true
                    installed = TargetApp.Updatable("1")
                }
            },
            object : OriginalAppRepository {
                override fun isKeeping() = keepsOriginal

                override suspend fun kept() = keptOriginal

                override suspend fun setKeeping(keep: Boolean) {
                    keepingChanges += keep
                    keepsOriginal = keep
                    if (!keep) keptOriginal = null
                }
            },
        )
    }
    private val state get() = viewModel.uiState.value

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `signing key option follows key presence and modal state`() {
        assertNull(state.signingKeyAction)
        installed = TargetApp.Unsupported("2")
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(SigningKeyAction.RESTORE, state.signingKeyAction)
        viewModel.onIntent(PatcherIntent.BackUpSigningKey("content://save"))
        viewModel.onIntent(PatcherIntent.Patch)
        assertNull(state.signingKeyAction)
        viewModel.onIntent(PatcherIntent.RestoreSigningKey("content://restore"))
        viewModel.onIntent(PatcherIntent.CancelUnsupportedVersion)
        hasSigningKey = true
        patched = true
        installed = TargetApp.Updatable("1")
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(Action.INSTALL, state.action)
        assertEquals(SigningKeyAction.SAVE, state.signingKeyAction)
        viewModel.onIntent(PatcherIntent.RestoreSigningKey("content://restore"))
        viewModel.onIntent(PatcherIntent.RequestDiscard)
        assertNull(state.signingKeyAction)
        viewModel.onIntent(PatcherIntent.BackUpSigningKey("content://save"))
        assertTrue(signingKeyUris.isEmpty())
    }

    @Test
    fun `backup success is cleared when the next backup starts and failure hides provider details`() {
        hasSigningKey = true
        viewModel.onIntent(PatcherIntent.Refresh)
        val uri = "content://save"
        viewModel.onIntent(PatcherIntent.BackUpSigningKey(uri))
        assertEquals(SigningKeyAction.SAVE, state.signingKeySuccess)
        assertNull(state.error)

        val gate = CompletableDeferred<Unit>()
        signingKeyGate = gate
        signingKeyFailure = IOException(uri)
        viewModel.onIntent(PatcherIntent.BackUpSigningKey(uri))
        try {
            assertEquals(Work.BACKING_UP_KEY, state.work)
            assertNull(state.signingKeySuccess)
            assertNull(state.signingKeyAction)
            viewModel.onIntent(PatcherIntent.Patch)
            viewModel.onIntent(PatcherIntent.BackUpSigningKey("content://another"))
            assertTrue(createAgreements.isEmpty())
            assertEquals(listOf(uri, uri), signingKeyUris)
        } finally {
            gate.complete(Unit)
        }
        assertEquals(Failure.SigningKey, state.error)
        assertNull(state.signingKeySuccess)
    }

    @Test
    fun `invalid restore is shown and a successful retry refreshes the installed LINE`() {
        installed = TargetApp.Modified("1")
        viewModel.onIntent(PatcherIntent.Refresh)
        val intent = PatcherIntent.RestoreSigningKey("content://restore")
        signingKeyFailure = InvalidSigningKeyBackup()
        viewModel.onIntent(intent)
        assertEquals(Failure.InvalidBackup, state.error)
        assertNull(state.signingKeySuccess)
        assertEquals(SigningKeyAction.RESTORE, state.signingKeyAction)

        signingKeyFailure = null
        viewModel.onIntent(intent)
        assertNull(state.error)
        assertEquals(SigningKeyAction.RESTORE, state.signingKeySuccess)
        assertEquals(SigningKeyAction.SAVE, state.signingKeyAction)
        assertEquals(TargetApp.Updatable("1"), state.target)
    }

    @Test
    fun `restore picker result works before the target is known`() {
        assertNull(state.target)
        val uri = "content://restore"
        viewModel.onIntent(PatcherIntent.RestoreSigningKey(uri))
        assertEquals(listOf(uri), signingKeyUris)
        assertEquals(SigningKeyAction.RESTORE, state.signingKeySuccess)
    }

    @Test
    fun `backup picker result works before the target is known`() {
        hasSigningKey = true
        assertNull(state.target)
        val uri = "content://save"
        viewModel.onIntent(PatcherIntent.BackUpSigningKey(uri))
        assertEquals(listOf(uri), signingKeyUris)
        assertEquals(SigningKeyAction.SAVE, state.signingKeySuccess)
    }

    @Test
    fun `signing key picker results are ignored while patching`() {
        val gate = CompletableDeferred<Unit>()
        creationGate = gate
        viewModel.onIntent(PatcherIntent.Refresh)
        viewModel.onIntent(PatcherIntent.Patch)
        try {
            assertEquals(Work.PATCHING, state.work)
            assertNull(state.signingKeyAction)
            viewModel.onIntent(PatcherIntent.BackUpSigningKey("content://save"))
            viewModel.onIntent(PatcherIntent.RestoreSigningKey("content://restore"))
            assertTrue(signingKeyUris.isEmpty())
        } finally {
            gate.complete(Unit)
        }
    }

    @Test
    fun `leads from the original to the patched app`() {
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(Action.PATCH, state.action)
        assertTrue(state.canChooseFile)

        viewModel.onIntent(PatcherIntent.Patch)
        assertEquals(listOf(false), createAgreements)
        assertEquals(Action.UNINSTALL_ORIGINAL, state.action)
        assertTrue(state.isPatchedReady)
        assertFalse(state.canChooseFile)

        // Ignored while the original is installed
        viewModel.onIntent(PatcherIntent.Install)
        assertEquals(TargetApp.Patchable("1"), state.target)

        installed = TargetApp.NotInstalled
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(Action.INSTALL, state.action)

        viewModel.onIntent(PatcherIntent.Install)
        assertEquals(TargetApp.Updatable("1"), state.target)
        assertNull(state.action)
    }

    @Test
    fun `creation reports advance progress and the next work resets the patch count`() {
        savedSelection = setOf(HIDE_CHAT_LIST_ADS, LinePatch.HIDE_HOME_ADS)
        val gate = CompletableDeferred<Unit>()
        creationGate = gate
        viewModel.onIntent(PatcherIntent.Refresh)
        viewModel.onIntent(PatcherIntent.PatchFile("content://downloads/line"))

        assertEquals(Work.CHECKING_FILE, state.work)
        assertEquals(0, state.donePatches)
        assertEquals(0f..0.05f, state.progress)
        assertNull(state.action)
        var previousLimit = 0.05f
        fun report(step: PatchStep, work: Work, donePatches: Int) {
            reportProgress(PatchProgress(step, donePatches))
            assertEquals(work, state.work)
            assertEquals(donePatches, state.donePatches)
            val progress = requireNotNull(state.progress)
            assertTrue(progress.start >= previousLimit)
            assertTrue(progress.endInclusive in progress.start..1f)
            assertNull(state.action)
            previousLimit = progress.endInclusive
        }
        try {
            report(PatchStep.PATCHING, Work.PATCHING, 0)
            report(PatchStep.PATCHING, Work.PATCHING, 1)
            report(PatchStep.PATCHING, Work.PATCHING, 2)
            report(PatchStep.WRITING, Work.WRITING, 2)
            report(PatchStep.SIGNING, Work.SIGNING, 2)
        } finally {
            gate.complete(Unit)
        }
        assertNull(state.progress)
        assertEquals(Action.UNINSTALL_ORIGINAL, state.action)

        hasSigningKey = true
        viewModel.onIntent(PatcherIntent.Refresh)
        val keyGate = CompletableDeferred<Unit>()
        signingKeyGate = keyGate
        viewModel.onIntent(PatcherIntent.BackUpSigningKey("content://save"))
        try {
            assertEquals(Work.BACKING_UP_KEY, state.work)
            assertEquals(0, state.donePatches)
            assertNull(state.progress)
        } finally {
            keyGate.complete(Unit)
        }
        assertEquals(Action.UNINSTALL_ORIGINAL, state.action)
    }

    @Test
    fun `all patches start selected and toggles are saved and passed to create`() {
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(defaultPatches, state.selectedPatches)
        viewModel.onIntent(PatcherIntent.TogglePatch(HIDE_CHAT_LIST_ADS))
        assertEquals(defaultPatches - HIDE_CHAT_LIST_ADS, state.selectedPatches)
        assertEquals(state.selectedPatches, savedSelection)

        viewModel.onIntent(PatcherIntent.TogglePatch(HIDE_CHAT_LIST_ADS))
        assertEquals(defaultPatches, savedSelection)
        viewModel.onIntent(PatcherIntent.Patch)
        assertEquals(defaultPatches, receivedSelection)
    }

    @Test
    fun `the prepared copy shows its own patches and locks selection`() {
        installed = TargetApp.NotInstalled
        savedSelection = emptySet()
        copySelection = setOf(HIDE_CHAT_LIST_ADS)
        patched = true
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(copySelection, state.selectedPatches)
        assertFalse(state.canTogglePatches)
        viewModel.onIntent(PatcherIntent.TogglePatch(HIDE_CHAT_LIST_ADS))
        assertEquals(copySelection, state.selectedPatches)
        assertTrue(savedSelection.isEmpty())

        viewModel.onIntent(PatcherIntent.RequestDiscard)
        viewModel.onIntent(PatcherIntent.ConfirmDiscard)
        assertEquals(emptySet(), state.selectedPatches)
        assertTrue(state.canTogglePatches)
    }

    @Test
    fun `empty selection shows disabled sources and ignores patch intents`() {
        savedSelection = emptySet()
        viewModel.onIntent(PatcherIntent.PatchFile("content://downloads/line"))
        assertNull(state.target)
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(PatchSource.Installed, state.patchSource)
        assertTrue(state.showFileOption)
        assertNull(state.action)
        assertFalse(state.canChooseFile)

        viewModel.onIntent(PatcherIntent.Patch)
        viewModel.onIntent(PatcherIntent.PatchFile("content://downloads/line"))
        assertTrue(createAgreements.isEmpty())
    }

    @Test
    fun `selection is locked during work and the version warning`() {
        val gate = CompletableDeferred<Unit>()
        creationGate = gate
        failure = UnsupportedPatchVersion("2")
        viewModel.onIntent(PatcherIntent.Refresh)
        viewModel.onIntent(PatcherIntent.PatchFile("content://downloads/line"))
        try {
            assertFalse(state.canTogglePatches)
            viewModel.onIntent(PatcherIntent.TogglePatch(HIDE_CHAT_LIST_ADS))
            assertEquals(defaultPatches, state.selectedPatches)
        } finally {
            gate.complete(Unit)
        }

        assertFalse(state.canTogglePatches)
        viewModel.onIntent(PatcherIntent.TogglePatch(HIDE_CHAT_LIST_ADS))
        assertEquals(defaultPatches, savedSelection)
        viewModel.onIntent(PatcherIntent.CancelUnsupportedVersion)
        assertTrue(state.canTogglePatches)
    }

    @Test
    fun `running out of memory is shown and can be retried`() {
        failure = OutOfMemoryError("heap")
        viewModel.onIntent(PatcherIntent.Refresh)
        viewModel.onIntent(PatcherIntent.Patch)
        assertEquals(Failure.Other("heap"), state.error)
        assertEquals(Action.PATCH, state.action)
    }

    @Test
    fun `a ready copy requires install permission before uninstall or install`() {
        installAllowed = false
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(Action.PATCH, state.action)
        viewModel.onIntent(PatcherIntent.Patch)
        assertEquals(Action.ALLOW_INSTALL, state.action)
        assertFalse(state.canChooseFile)

        installAllowed = true
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(Action.UNINSTALL_ORIGINAL, state.action)

        installed = TargetApp.NotInstalled
        installAllowed = false
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(Action.ALLOW_INSTALL, state.action)
        assertFalse(state.canChooseFile)
        viewModel.onIntent(PatcherIntent.Install)
        assertTrue(patched)

        installAllowed = true
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(Action.INSTALL, state.action)
    }

    @Test
    fun `unsupported installed LINE is patched only after agreement`() {
        installed = TargetApp.Unsupported("2")
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(Action.PATCH, state.action)
        assertTrue(state.canChooseFile)

        viewModel.onIntent(PatcherIntent.Patch)
        assertEquals(VersionWarning("2", PatchSource.Installed), state.versionWarning)
        assertTrue(createAgreements.isEmpty())
        assertFalse(state.isPatchedReady)

        viewModel.onIntent(PatcherIntent.CancelUnsupportedVersion)
        assertNull(state.versionWarning)
        assertNull(state.error)
        assertEquals(Action.PATCH, state.action)
        assertTrue(state.canChooseFile)

        viewModel.onIntent(PatcherIntent.Patch)
        viewModel.onIntent(PatcherIntent.ConfirmUnsupportedVersion)
        assertEquals(listOf(true), createAgreements)
        assertEquals(listOf<PatchSource>(PatchSource.Installed), receivedSources)
        assertNull(state.versionWarning)
        assertEquals(Action.UNINSTALL_ORIGINAL, state.action)
    }

    @Test
    fun `a file can be patched without installed LINE`() {
        installed = TargetApp.NotInstalled
        viewModel.onIntent(PatcherIntent.Refresh)
        assertTrue(state.canChooseFile)

        viewModel.onIntent(PatcherIntent.PatchFile("content://downloads/line"))
        assertEquals(Action.INSTALL, state.action)
    }

    @Test
    fun `a rejected file keeps both sources available and never offers uninstall`() {
        failure = RejectedPatchFile(Reason.MISSING_SPLITS)
        viewModel.onIntent(PatcherIntent.Refresh)
        viewModel.onIntent(PatcherIntent.PatchFile("content://downloads/base"))

        assertEquals(Failure.File(Reason.MISSING_SPLITS), state.error)
        assertFalse(state.isPatchedReady)
        assertEquals(Action.PATCH, state.action)
        assertTrue(state.canChooseFile)
    }

    @Test
    fun `unsupported file is checked again and patched from the same URI after agreement`() {
        installed = TargetApp.NotInstalled
        failure = UnsupportedPatchVersion("2")
        val uri = "content://downloads/line"
        viewModel.onIntent(PatcherIntent.Refresh)
        assertTrue(state.canChooseFile)
        assertEquals(listOf("1", "1.1"), state.supportedVersions)

        viewModel.onIntent(PatcherIntent.PatchFile(uri))
        assertEquals(listOf(false), createAgreements)
        assertEquals(Work.CHECKING_FILE, workOnCreate)
        assertEquals(VersionWarning("2", PatchSource.File(uri)), state.versionWarning)
        assertFalse(state.isPatchedReady)
        assertNull(state.error)
        assertNull(state.work)

        viewModel.onIntent(PatcherIntent.ConfirmUnsupportedVersion)
        assertEquals(listOf(false, true), createAgreements)
        assertEquals(listOf<PatchSource>(PatchSource.File(uri), PatchSource.File(uri)), receivedSources)
        assertEquals(Work.CHECKING_FILE, workOnCreate)
        assertNull(state.versionWarning)
        assertEquals(Action.INSTALL, state.action)
    }

    @Test
    fun `cancelling an unsupported file warning restores the screen without an error`() {
        failure = UnsupportedPatchVersion("2")
        viewModel.onIntent(PatcherIntent.Refresh)
        viewModel.onIntent(PatcherIntent.PatchFile("content://downloads/line"))
        viewModel.onIntent(PatcherIntent.CancelUnsupportedVersion)
        viewModel.onIntent(PatcherIntent.ConfirmUnsupportedVersion)

        assertEquals(listOf(false), createAgreements)
        assertNull(state.versionWarning)
        assertNull(state.error)
        assertFalse(state.isPatchedReady)
        assertEquals(Action.PATCH, state.action)
        assertTrue(state.canChooseFile)
    }

    @Test
    fun `failed patch after agreement restores the screen without a ready copy`() {
        failure = UnsupportedPatchVersion("2")
        viewModel.onIntent(PatcherIntent.Refresh)
        viewModel.onIntent(PatcherIntent.PatchFile("content://downloads/line"))
        failure = IllegalStateException("Fingerprint did not match")
        viewModel.onIntent(PatcherIntent.ConfirmUnsupportedVersion)

        assertEquals(listOf(false, true), createAgreements)
        assertEquals(Failure.Other("Fingerprint did not match"), state.error)
        assertNull(state.versionWarning)
        assertNull(state.work)
        assertFalse(state.isPatchedReady)
        assertEquals(Action.PATCH, state.action)
        assertTrue(state.canChooseFile)
    }

    @Test
    fun `modified LINE needs a file and then uninstall`() {
        installed = TargetApp.Modified("1")
        viewModel.onIntent(PatcherIntent.Refresh)
        assertNull(state.action)
        assertTrue(state.canChooseFile)
        viewModel.onIntent(PatcherIntent.Patch)
        assertTrue(createAgreements.isEmpty())

        val uri = "content://downloads/line"
        viewModel.onIntent(PatcherIntent.PatchFile(uri))
        assertEquals(listOf<PatchSource>(PatchSource.File(uri)), receivedSources)
        assertEquals(Action.UNINSTALL_ORIGINAL, state.action)
        assertFalse(state.canChooseFile)
    }

    @Test
    fun `updatable LINE can install a new copy directly after permission`() {
        installed = TargetApp.Updatable("1")
        installAllowed = false
        viewModel.onIntent(PatcherIntent.Refresh)
        assertNull(state.action)
        assertTrue(state.canChooseFile)
        viewModel.onIntent(PatcherIntent.Patch)
        assertTrue(createAgreements.isEmpty())

        viewModel.onIntent(PatcherIntent.PatchFile("content://downloads/line"))
        assertEquals(Action.ALLOW_INSTALL, state.action)
        assertFalse(state.canChooseFile)

        installAllowed = true
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(Action.INSTALL, state.action)
        viewModel.onIntent(PatcherIntent.Install)
        assertNull(state.action)
    }

    @Test
    fun `file version warning survives refresh for modified and updatable LINE`() {
        installed = TargetApp.Modified("1")
        failure = UnsupportedPatchVersion("2")
        val uri = "content://downloads/line"
        viewModel.onIntent(PatcherIntent.Refresh)
        viewModel.onIntent(PatcherIntent.PatchFile(uri))
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(VersionWarning("2", PatchSource.File(uri)), state.versionWarning)

        installed = TargetApp.Updatable("1")
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(VersionWarning("2", PatchSource.File(uri)), state.versionWarning)
        viewModel.onIntent(PatcherIntent.ConfirmUnsupportedVersion)
        assertEquals(Action.INSTALL, state.action)
    }

    @Test
    fun `updatable LINE patches from the kept original`() {
        installed = TargetApp.Updatable("1")
        viewModel.onIntent(PatcherIntent.Refresh)
        assertNull(state.patchSource)
        assertNull(state.action)

        keptOriginal = KeptOriginal("1", 100)
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(keptOriginal, state.keptOriginal)
        assertEquals(PatchSource.Kept, state.patchSource)
        assertEquals(Action.PATCH, state.action)

        viewModel.onIntent(PatcherIntent.Patch)
        assertEquals(listOf<PatchSource>(PatchSource.Kept), receivedSources)
        assertEquals(Work.CHECKING_FILE, workOnCreate)
        assertEquals(Action.INSTALL, state.action)
    }

    @Test
    fun `unsupported kept original is patched from the same source after agreement`() {
        installed = TargetApp.Updatable("1")
        keptOriginal = KeptOriginal("2", 100)
        failure = UnsupportedPatchVersion("2")
        viewModel.onIntent(PatcherIntent.Refresh)

        viewModel.onIntent(PatcherIntent.Patch)
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(VersionWarning("2", PatchSource.Kept), state.versionWarning)

        viewModel.onIntent(PatcherIntent.ConfirmUnsupportedVersion)
        assertEquals(listOf<PatchSource>(PatchSource.Kept, PatchSource.Kept), receivedSources)
        assertEquals(listOf(false, true), createAgreements)
        assertNull(state.versionWarning)
        assertEquals(Action.INSTALL, state.action)
    }

    @Test
    fun `kept version warning is cleared when the original is gone`() {
        installed = TargetApp.Updatable("1")
        keptOriginal = KeptOriginal("2", 100)
        failure = UnsupportedPatchVersion("2")
        viewModel.onIntent(PatcherIntent.Refresh)
        viewModel.onIntent(PatcherIntent.Patch)

        keptOriginal = null
        viewModel.onIntent(PatcherIntent.Refresh)
        assertNull(state.versionWarning)
        viewModel.onIntent(PatcherIntent.ConfirmUnsupportedVersion)
        assertEquals(listOf(false), createAgreements)
    }

    @Test
    fun `turning off keeping asks only if there is a kept original`() {
        viewModel.onIntent(PatcherIntent.Refresh)
        viewModel.onIntent(PatcherIntent.ToggleKeepOriginal)
        assertFalse(state.showStopKeepingConfirmation)
        assertFalse(state.keepsOriginal)
        assertEquals(listOf(false), keepingChanges)

        viewModel.onIntent(PatcherIntent.ToggleKeepOriginal)
        assertTrue(state.keepsOriginal)
        val original = KeptOriginal("1", 100)
        keptOriginal = original
        viewModel.onIntent(PatcherIntent.Refresh)

        viewModel.onIntent(PatcherIntent.ToggleKeepOriginal)
        assertTrue(state.showStopKeepingConfirmation)
        viewModel.onIntent(PatcherIntent.CancelStopKeeping)
        viewModel.onIntent(PatcherIntent.ConfirmStopKeeping)
        assertFalse(state.showStopKeepingConfirmation)
        assertTrue(state.keepsOriginal)
        assertEquals(original, state.keptOriginal)
        assertEquals(listOf(false, true), keepingChanges)

        viewModel.onIntent(PatcherIntent.ToggleKeepOriginal)
        viewModel.onIntent(PatcherIntent.ConfirmStopKeeping)
        assertFalse(state.showStopKeepingConfirmation)
        assertFalse(state.keepsOriginal)
        assertNull(state.keptOriginal)
        assertEquals(listOf(false, true, false), keepingChanges)
    }

    @Test
    fun `discard needs confirmation and cancelling keeps the copy`() {
        patched = true
        installAllowed = false
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(Action.ALLOW_INSTALL, state.action)
        assertTrue(state.canDiscard)

        viewModel.onIntent(PatcherIntent.ConfirmDiscard)
        assertEquals(0, discardCalls)
        viewModel.onIntent(PatcherIntent.RequestDiscard)
        assertTrue(state.showDiscardConfirmation)
        assertTrue(patched)

        viewModel.onIntent(PatcherIntent.CancelDiscard)
        viewModel.onIntent(PatcherIntent.ConfirmDiscard)
        assertFalse(state.showDiscardConfirmation)
        assertTrue(state.isPatchedReady)
        assertEquals(0, discardCalls)
    }

    @Test
    fun `confirming discard returns to choosing a source`() {
        installed = TargetApp.NotInstalled
        patched = true
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(Action.INSTALL, state.action)

        viewModel.onIntent(PatcherIntent.RequestDiscard)
        viewModel.onIntent(PatcherIntent.ConfirmDiscard)

        assertEquals(1, discardCalls)
        assertFalse(state.showDiscardConfirmation)
        assertFalse(state.isPatchedReady)
        assertFalse(state.canDiscard)
        assertNull(state.action)
        assertTrue(state.canChooseFile)
        assertEquals(TargetApp.NotInstalled, state.target)
    }

    @Test
    fun `cancelling uninstall discards the copy and returns to patching`() {
        patched = true
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(Action.UNINSTALL_ORIGINAL, state.action)

        viewModel.onIntent(PatcherIntent.CancelUninstall)

        assertEquals(1, discardCalls)
        assertFalse(state.isPatchedReady)
        assertEquals(TargetApp.Patchable("1"), state.target)
        assertEquals(Action.PATCH, state.action)
        assertTrue(state.canChooseFile)
    }

    @Test
    fun `cancelling uninstall keeps the copy when LINE was already removed`() {
        patched = true
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(Action.UNINSTALL_ORIGINAL, state.action)
        installed = TargetApp.NotInstalled

        viewModel.onIntent(PatcherIntent.CancelUninstall)

        assertEquals(0, discardCalls)
        assertTrue(state.isPatchedReady)
        assertEquals(Action.INSTALL, state.action)
    }

    @Test
    fun `cancelling uninstall is ignored when the copy can be installed`() {
        installed = TargetApp.Updatable("1")
        patched = true
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(Action.INSTALL, state.action)

        viewModel.onIntent(PatcherIntent.CancelUninstall)

        assertEquals(0, discardCalls)
        assertTrue(state.isPatchedReady)
        assertEquals(Action.INSTALL, state.action)
    }

    @Test
    fun `discard is ignored while installing a ready copy`() {
        installed = TargetApp.NotInstalled
        patched = true
        val gate = CompletableDeferred<Unit>()
        installationGate = gate
        viewModel.onIntent(PatcherIntent.Refresh)
        viewModel.onIntent(PatcherIntent.Install)

        try {
            assertEquals(Work.INSTALLING, state.work)
            assertTrue(state.isPatchedReady)
            assertFalse(state.canDiscard)
            viewModel.onIntent(PatcherIntent.RequestDiscard)
            viewModel.onIntent(PatcherIntent.ConfirmDiscard)
            assertFalse(state.showDiscardConfirmation)
            assertEquals(0, discardCalls)
        } finally {
            gate.complete(Unit)
        }
    }
}
