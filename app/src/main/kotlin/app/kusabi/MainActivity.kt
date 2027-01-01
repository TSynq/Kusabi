package app.kusabi

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.kusabi.feature.patcher.data.InstalledTargetAppRepository
import app.kusabi.feature.patcher.data.LocalPatchedAppRepository
import app.kusabi.feature.patcher.presentation.PatcherScreen
import app.kusabi.feature.patcher.presentation.PatcherViewModel

class MainActivity : ComponentActivity() {
    // shortcut: dependencies are wired by hand, use Hilt when several features share them
    private val patcherViewModel: PatcherViewModel by viewModels {
        viewModelFactory {
            initializer {
                PatcherViewModel(
                    InstalledTargetAppRepository(applicationContext.packageManager),
                    LocalPatchedAppRepository(applicationContext),
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val colors = if (isSystemInDarkTheme()) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
            MaterialTheme(colorScheme = colors) {
                PatcherScreen(patcherViewModel)
            }
        }
    }
}
