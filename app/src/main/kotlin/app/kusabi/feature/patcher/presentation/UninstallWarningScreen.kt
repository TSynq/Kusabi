package app.kusabi.feature.patcher.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kusabi.R

@Composable
internal fun UninstallWarningScreen(onUninstall: () -> Unit, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    PatcherPage(rememberScrollState(), arrangement = Arrangement.SpaceBetween) {
        Spacer(Modifier)
        Column(
            modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 400.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                painterResource(R.drawable.ic_alert),
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = colors.error,
            )
            Text(
                stringResource(R.string.uninstall_warning),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(R.string.uninstall_other_users),
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onUninstall,
                Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = ButtonShape,
                // The dark scheme's error colour is a pale pink, which does not look dangerous as a button.
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB3213A), contentColor = Color.White),
            ) {
                Text(stringResource(R.string.uninstall), textAlign = TextAlign.Center)
            }
            OutlinedButton(onCancel, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = ButtonShape) {
                Text(stringResource(R.string.cancel), textAlign = TextAlign.Center)
            }
        }
    }
}
