package com.dchernykh.healthyalice.mobile.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dchernykh.healthyalice.core.talk.Phase
import com.dchernykh.healthyalice.core.talk.Talk
import com.dchernykh.healthyalice.mobile.AssistantApp
import com.dchernykh.healthyalice.mobile.R
import com.dchernykh.healthyalice.mobile.hear.describe

@Composable
internal fun AssistantTab(
    app: AssistantApp,
    onSettings: () -> Unit,
) = Page {
    val talk by app.session.talk.collectAsStateWithLifecycle()
    val hearing by app.ears.hearing.collectAsStateWithLifecycle()
    Text(app.harness.settings.name, style = MaterialTheme.typography.headlineLarge)
    Text(hearing.describe(LocalContext.current))
    ListenButton(app)
    ToDo(app, onSettings)
    Text(phase(talk.phase, app.harness.settings.name), style = MaterialTheme.typography.titleMedium)
    LastWords(talk)
    NowPlaying(app)
    Typed(isBusy = talk.phase == Phase.THINKING) { app.session.ask(it) }
}

@Composable
private fun ListenButton(app: AssistantApp) {
    val choices by app.settings.choices.collectAsStateWithLifecycle()
    var isRefused by rememberSaveable { mutableStateOf(false) }

    fun listen(isOn: Boolean) = app.settings.change { it.copy(listening = isOn) }

    val ask =
        rememberLauncherForActivityResult(RequestPermission()) { isAllowed ->
            isRefused = !isAllowed
            if (isAllowed) listen(true)
        }
    if (choices.listening) {
        OutlinedButton(onClick = { listen(false) }) { Text(stringResource(R.string.stop_listening)) }
    } else {
        Button(onClick = { ask.launch(Manifest.permission.RECORD_AUDIO) }) {
            Text(stringResource(R.string.start_listening))
        }
    }
    if (isRefused) Text(stringResource(R.string.microphone_refused), color = MaterialTheme.colorScheme.error)
}

@Composable
private fun phase(
    phase: Phase,
    name: String,
) = when (phase) {
    Phase.IDLE -> stringResource(R.string.phase_idle, name)
    Phase.WAITING -> stringResource(R.string.phase_waiting)
    Phase.THINKING -> stringResource(R.string.phase_thinking)
    Phase.SPEAKING -> stringResource(R.string.phase_speaking)
}

@Composable
private fun LastWords(talk: Talk) {
    if (talk.asked.isEmpty() && talk.answered.isEmpty()) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            if (talk.asked.isNotEmpty()) Text(talk.asked, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (talk.answered.isNotEmpty()) Text(talk.answered, style = MaterialTheme.typography.bodyLarge)
            if (talk.trouble.isNotEmpty()) Text(talk.trouble, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun NowPlaying(app: AssistantApp) {
    val track by app.player.playing.collectAsStateWithLifecycle()
    val title = track?.title ?: return
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).padding(vertical = 16.dp))
            TextButton(onClick = app.player::next) { Text(stringResource(R.string.next)) }
            TextButton(onClick = app.session::stop) { Text(stringResource(R.string.quiet)) }
        }
    }
}

@Composable
private fun Typed(
    isBusy: Boolean,
    onSend: (String) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    OutlinedTextField(
        text,
        onValueChange = { text = it },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.type_here)) },
    )
    Button(
        onClick = {
            onSend(text.trim())
            text = ""
        },
        enabled = text.isNotBlank() && !isBusy,
    ) { Text(stringResource(R.string.send)) }
}
