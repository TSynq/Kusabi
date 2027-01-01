package app.kusabi.feature.patcher

import app.kusabi.feature.patcher.domain.PatchStep
import app.kusabi.feature.patcher.domain.PatchedAppRepository
import app.kusabi.feature.patcher.domain.RejectedPatchFile
import app.kusabi.feature.patcher.domain.RejectedPatchFile.Reason
import app.kusabi.feature.patcher.domain.TargetApp
import app.kusabi.feature.patcher.domain.TargetAppRepository
import app.kusabi.feature.patcher.domain.UnsupportedPatchVersion
import app.kusabi.feature.patcher.presentation.PatcherIntent
import app.kusabi.feature.patcher.presentation.PatcherUiState.Action
import app.kusabi.feature.patcher.presentation.PatcherUiState.Failure
import app.kusabi.feature.patcher.presentation.PatcherUiState.Step
import app.kusabi.feature.patcher.presentation.PatcherUiState.VersionWarning
import app.kusabi.feature.patcher.presentation.PatcherUiState.Work
import app.kusabi.feature.patcher.presentation.PatcherViewModel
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
    private var installed: TargetApp = TargetApp.Patchable("1")
    private var patched = false
    private var installAllowed = true
    private var failure: Throwable? = null
    private var receivedUri: String? = null
    private val createAgreements = mutableListOf<Boolean>()
    private var workOnCreate: Work? = null
    private var installationGate: CompletableDeferred<Unit>? = null
    private var discardCalls = 0

    private val viewModel: PatcherViewModel by lazy {
        PatcherViewModel(
            object : TargetAppRepository {
                override val supportedVersions = listOf("1", "1.1")

                override suspend fun find() = installed
            },
            object : PatchedAppRepository {
                override suspend fun exists() = patched

                override fun canInstall() = installAllowed

                override suspend fun create(
                    fileUri: String?,
                    allowUnsupportedVersion: Boolean,
                    onStep: (PatchStep) -> Unit,
                ) {
                    receivedUri = fileUri
                    createAgreements += allowUnsupportedVersion
                    workOnCreate = state.work
                    failure?.let {
                        if (it !is UnsupportedPatchVersion || !allowUnsupportedVersion) throw it
                    }
                    patched = true
                }

                override suspend fun install(): Boolean {
                    installationGate?.await()
                    installed = TargetApp.Modified("1")
                    patched = false
                    return true
                }

                override suspend fun discard() {
                    discardCalls++
                    patched = false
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
    fun `leads from the original to the patched app`() {
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(Action.PATCH, state.action)
        assertTrue(state.canChooseFile)
        assertEquals(Step.COPY, state.currentStep)

        viewModel.onIntent(PatcherIntent.Patch)
        assertEquals(listOf(false), createAgreements)
        assertEquals(Action.UNINSTALL_ORIGINAL, state.action)
        assertFalse(state.canChooseFile)
        assertEquals(Step.UNINSTALL, state.currentStep)
        assertTrue(state.isStepDone(Step.COPY))

        // Ignored while the original is installed
        viewModel.onIntent(PatcherIntent.Install)
        assertEquals(TargetApp.Patchable("1"), state.target)

        installed = TargetApp.NotInstalled
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(Action.INSTALL, state.action)
        assertEquals(Step.INSTALL, state.currentStep)

        viewModel.onIntent(PatcherIntent.Install)
        assertEquals(TargetApp.Modified("1"), state.target)
        assertNull(state.action)
        assertNull(state.currentStep)
        assertTrue(Step.entries.all(state::isStepDone))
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
        assertEquals(VersionWarning("2"), state.versionWarning)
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
        assertNull(receivedUri)
        assertNull(state.versionWarning)
        assertEquals(Action.UNINSTALL_ORIGINAL, state.action)
    }

    @Test
    fun `a file can be patched without installed LINE`() {
        installed = TargetApp.NotInstalled
        viewModel.onIntent(PatcherIntent.Refresh)
        assertTrue(state.canChooseFile)
        assertEquals(Step.COPY, state.currentStep)
        assertTrue(state.isStepDone(Step.UNINSTALL))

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
        assertEquals(VersionWarning("2", uri), state.versionWarning)
        assertFalse(state.isPatchedReady)
        assertNull(state.error)
        assertNull(state.work)

        viewModel.onIntent(PatcherIntent.ConfirmUnsupportedVersion)
        assertEquals(listOf(false, true), createAgreements)
        assertEquals(uri, receivedUri)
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
    fun `modified LINE cannot be replaced from a file`() {
        installed = TargetApp.Modified("1")
        viewModel.onIntent(PatcherIntent.Refresh)
        viewModel.onIntent(PatcherIntent.PatchFile("content://downloads/line"))

        assertNull(receivedUri)
        assertNull(state.action)
        assertFalse(state.canChooseFile)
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
    fun `discard before uninstall keeps the installed LINE available as a source`() {
        patched = true
        viewModel.onIntent(PatcherIntent.Refresh)
        assertEquals(Action.UNINSTALL_ORIGINAL, state.action)

        viewModel.onIntent(PatcherIntent.RequestDiscard)
        viewModel.onIntent(PatcherIntent.ConfirmDiscard)

        assertFalse(state.isPatchedReady)
        assertEquals(TargetApp.Patchable("1"), state.target)
        assertEquals(Action.PATCH, state.action)
        assertTrue(state.canChooseFile)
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
