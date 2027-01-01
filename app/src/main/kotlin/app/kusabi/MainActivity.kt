package app.kusabi

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.kusabi.feature.patcher.data.InstalledTargetAppRepository
import app.kusabi.feature.patcher.data.LocalOriginalAppRepository
import app.kusabi.feature.patcher.data.LocalPatchedAppRepository
import app.kusabi.feature.patcher.data.LocalSigningKeyRepository
import app.kusabi.feature.patcher.data.StoredPatchSelectionRepository
import app.kusabi.feature.patcher.presentation.PatcherScreen
import app.kusabi.feature.patcher.presentation.PatcherViewModel
import app.kusabi.ui.theme.KusabiTheme

class MainActivity : ComponentActivity() {
    // shortcut: dependencies are wired by hand, use Hilt when several features share them
    private val patcherViewModel: PatcherViewModel by viewModels {
        viewModelFactory {
            initializer {
                val originals = LocalOriginalAppRepository(applicationContext)
                PatcherViewModel(
                    InstalledTargetAppRepository(applicationContext),
                    LocalPatchedAppRepository(applicationContext, originals),
                    StoredPatchSelectionRepository(applicationContext),
                    LocalSigningKeyRepository(applicationContext),
                    originals,
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            KusabiTheme {
                PatcherScreen(patcherViewModel)
            }
        }
    }
}
