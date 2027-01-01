package app.kusabi.feature.patcher.presentation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kusabi.R
import app.kusabi.feature.patcher.domain.TargetApp
import app.kusabi.feature.patcher.presentation.PatcherUiState.Action

@Composable
fun PatcherScreen(viewModel: PatcherViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var patchListOpen by rememberSaveable { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    val homeScroll = rememberScrollState()
    val patchListScroll = rememberScrollState()
    val settingsScroll = rememberScrollState()
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.onIntent(PatcherIntent.PatchFile(it.toString())) }
    }
    val backupCreator = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        uri?.let { viewModel.onIntent(PatcherIntent.BackUpSigningKey(it.toString())) }
    }
    val backupPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.onIntent(PatcherIntent.RestoreSigningKey(it.toString())) }
    }

    // LINE can be installed, updated or removed while Kusabi is in the background.
    LifecycleResumeEffect(viewModel) {
        viewModel.onIntent(PatcherIntent.Refresh)
        onPauseOrDispose { }
    }
    // Kusabi can be resumed before Android has finished removing LINE.
    DisposableEffect(viewModel) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = viewModel.onIntent(PatcherIntent.Refresh)
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    val work = state.work?.takeUnless {
        !state.isPatchedReady && (it.isKeyWork || it == PatcherUiState.Work.CHANGING_ORIGINAL_SETTING)
    }
    val action = state.action
    val showNavigation = state.target != null && work == null && !state.isPatchedReady
    LaunchedEffect(state.isPatchedReady) {
        if (state.isPatchedReady) {
            settingsOpen = false
            patchListOpen = false
        }
    }
    val cancelUninstall = { viewModel.onIntent(PatcherIntent.CancelUninstall) }
    BackHandler(
        enabled = action == Action.UNINSTALL_ORIGINAL ||
            (showNavigation && (patchListOpen || settingsOpen)),
    ) {
        when {
            action == Action.UNINSTALL_ORIGINAL -> cancelUninstall()
            patchListOpen -> patchListOpen = false
            else -> settingsOpen = false
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            if (showNavigation && !patchListOpen) {
                NavigationBar(
                    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                ) {
                    NavigationBarItem(
                        selected = !settingsOpen,
                        onClick = { settingsOpen = false },
                        icon = { Icon(painterResource(R.drawable.ic_patch), contentDescription = null) },
                        label = { Text(stringResource(R.string.tab_patch)) },
                    )
                    NavigationBarItem(
                        selected = settingsOpen,
                        onClick = { settingsOpen = true },
                        icon = { Icon(painterResource(R.drawable.ic_settings), contentDescription = null) },
                        label = { Text(stringResource(R.string.tab_settings)) },
                    )
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            when {
                work != null -> WorkScreen(state, work)
                action == Action.UNINSTALL_ORIGINAL -> UninstallWarningScreen(
                    onUninstall = {
                        if (viewModel.uiState.value.action == Action.UNINSTALL_ORIGINAL) {
                            context.startActivity(Intent(Intent.ACTION_DELETE, "package:jp.naver.line.android".toUri()))
                        }
                    },
                    onCancel = cancelUninstall,
                )
                action == Action.ALLOW_INSTALL || action == Action.INSTALL -> ReadyScreen(
                    state = state,
                    onInstall = { viewModel.onIntent(PatcherIntent.Install) },
                    onAllowInstall = {
                        val packageUri = "package:${context.packageName}".toUri()
                        context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri))
                    },
                    onDiscard = { viewModel.onIntent(PatcherIntent.RequestDiscard) },
                )
                state.target == null -> Unit
                patchListOpen -> PatchListScreen(
                    state,
                    patchListScroll,
                    onBack = { patchListOpen = false },
                    onToggle = { viewModel.onIntent(PatcherIntent.TogglePatch(it)) },
                )
                settingsOpen -> SettingsScreen(
                    state,
                    settingsScroll,
                    onSave = { backupCreator.launch("kusabi-signing-key.keystore") },
                    onRestore = { backupPicker.launch(arrayOf("*/*")) },
                    onToggleKeepOriginal = { viewModel.onIntent(PatcherIntent.ToggleKeepOriginal) },
                )
                else -> HomeScreen(
                    state = state,
                    scroll = homeScroll,
                    onOpenPatches = { patchListOpen = true },
                    onPatch = { viewModel.onIntent(PatcherIntent.Patch) },
                    onChooseFile = { filePicker.launch(arrayOf("*/*")) },
                )
            }
        }
    }

    state.versionWarning?.let { warning ->
        PatcherDialog(
            title = R.string.unsupported_version_title,
            text = stringResource(
                R.string.unsupported_version_warning, warning.version, state.supportedVersions.joinToString(),
            ) + if (state.skipsUninstall) "" else stringResource(R.string.unsupported_version_uninstall_warning),
            confirm = R.string.unsupported_version_confirm,
            onConfirm = { viewModel.onIntent(PatcherIntent.ConfirmUnsupportedVersion) },
            onDismiss = { viewModel.onIntent(PatcherIntent.CancelUnsupportedVersion) },
        )
    }
    if (state.showStopKeepingConfirmation) {
        PatcherDialog(
            title = R.string.stop_keeping_title,
            text = stringResource(R.string.stop_keeping_text),
            confirm = R.string.stop_keeping_confirm,
            destructive = true,
            onConfirm = { viewModel.onIntent(PatcherIntent.ConfirmStopKeeping) },
            onDismiss = { viewModel.onIntent(PatcherIntent.CancelStopKeeping) },
        )
    }
    if (state.showDiscardConfirmation) {
        PatcherDialog(
            title = R.string.discard_confirm_title,
            text = stringResource(
                if (state.target == TargetApp.NotInstalled) R.string.discard_confirm_no_line
                else R.string.discard_confirm_text,
            ),
            confirm = R.string.discard_confirm,
            destructive = true,
            onConfirm = { viewModel.onIntent(PatcherIntent.ConfirmDiscard) },
            onDismiss = { viewModel.onIntent(PatcherIntent.CancelDiscard) },
        )
    }
}

@Composable
internal fun PatcherPage(
    scroll: ScrollState,
    modifier: Modifier = Modifier,
    arrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.(viewportHeight: Dp) -> Unit,
) {
    BoxWithConstraints(modifier.widthIn(max = 560.dp).fillMaxSize()) {
        val viewportHeight = maxHeight
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(scroll)
                .heightIn(min = viewportHeight).padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = arrangement,
        ) {
            content(viewportHeight)
        }
    }
}
