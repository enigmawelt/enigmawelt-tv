package de.enigmawelt.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.launch

private sealed interface UpdateStep {
    data object Idle : UpdateStep
    data class Downloading(val percent: Int) : UpdateStep
    data object Installing : UpdateStep
    data class Failed(val message: String) : UpdateStep
}

/** Neue Version: Hinweise zeigen, ggf. Erlaubnis holen, herunterladen, Installer starten. */
@Composable
fun UpdateScreen(info: UpdateInfo) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf<UpdateStep>(UpdateStep.Idle) }
    var canInstall by remember { mutableStateOf(Updater.canInstall(context)) }
    val focus = remember { FocusRequester() }

    // Zurück aus den Einstellungen oder vom Installer (abgebrochen) → Zustand neu prüfen
    LifecycleResumeEffect(Unit) {
        canInstall = Updater.canInstall(context)
        if (step == UpdateStep.Installing) step = UpdateStep.Idle
        onPauseOrDispose { }
    }

    fun start() {
        if (!canInstall) { Updater.openInstallSettings(context); return }
        scope.launch {
            step = UpdateStep.Downloading(0)
            step = try {
                val apk = Updater.download(context, info) { step = UpdateStep.Downloading(it) }
                Updater.install(context, apk)
                UpdateStep.Installing
            } catch (e: Exception) {
                UpdateStep.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(64.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.update_title, info.versionName), style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.update_installed, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        if (info.notes.isNotBlank()) {
            Spacer(Modifier.height(20.dp))
            Text(info.notes, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.widthIn(max = 760.dp), maxLines = 10)
        }
        Spacer(Modifier.height(32.dp))
        when (val s = step) {
            is UpdateStep.Downloading -> Text(
                if (s.percent >= 0) stringResource(R.string.update_downloading, s.percent)
                else stringResource(R.string.update_downloading_unknown),
                style = MaterialTheme.typography.titleMedium,
            )
            UpdateStep.Installing -> Text(stringResource(R.string.update_installing), style = MaterialTheme.typography.titleMedium)
            else -> {
                if (!canInstall) {
                    Text(
                        stringResource(R.string.update_permission),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.widthIn(max = 760.dp),
                    )
                    Spacer(Modifier.height(16.dp))
                }
                if (s is UpdateStep.Failed) {
                    Text(stringResource(R.string.update_failed, s.message), color = MaterialTheme.colorScheme.tertiary)
                    Spacer(Modifier.height(16.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button(onClick = ::start, modifier = Modifier.focusRequester(focus)) {
                        Text(stringResource(if (canInstall) R.string.update_now else R.string.update_open_settings))
                    }
                }
                LaunchedEffect(canInstall, s) { focus.tryFocus() }
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.update_back_hint), color = Color.Gray, style = MaterialTheme.typography.bodySmall)
    }
}
