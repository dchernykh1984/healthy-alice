package com.dchernykh.healthyalice.wear

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Whoever opens the app has something to say, so it listens at once. */
class MainActivity : ComponentActivity() {
    private val question by lazy { Question(applicationContext) }

    // The rule is about activities with fragments, and there are none here.
    @SuppressLint("InvalidFragmentVersionForActivityResult")
    private val permission =
        registerForActivityResult(RequestPermission()) { isAllowed -> if (isAllowed) ask() else question.refused() }

    private var asking: Job? = null
    private val isAsking get() = asking?.isActive == true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by question.state.collectAsStateWithLifecycle()
            MaterialTheme {
                AppScaffold {
                    Talk(state, onTap = { if (isAsking) asking?.cancel() else askIfAllowed() })
                }
            }
        }
        if (savedInstanceState == null) askIfAllowed()
    }

    /** Opened again while Android still kept it. A wrist raised to read the answer once more does not come here. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!isAsking) askIfAllowed()
    }

    private fun askIfAllowed() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            ask()
        } else {
            permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun ask() {
        asking = lifecycleScope.launch { question.ask() }
    }
}

@Composable
private fun Talk(
    state: Asked,
    onTap: () -> Unit,
) {
    KeepScreenOn(state.step != Step.IDLE)
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 40.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        Button(onTap) { Text(stringResource(state.step.button)) }
        val answer = state.trouble?.let { stringResource(it) } ?: state.answer
        if (state.heard.isNotEmpty()) {
            Text(state.heard, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        if (answer.isNotEmpty()) Text(answer, textAlign = TextAlign.Center)
    }
}

/** A watch that turns its screen off turns the microphone off with it. */
@Composable
private fun KeepScreenOn(isOn: Boolean) {
    val view = LocalView.current
    DisposableEffect(isOn) {
        view.keepScreenOn = isOn
        onDispose { view.keepScreenOn = false }
    }
}

private val Step.button
    get() =
        when (this) {
            Step.IDLE -> R.string.speak
            Step.CONNECTING -> R.string.connecting
            Step.LISTENING -> R.string.listening
            Step.THINKING -> R.string.thinking
            Step.SPEAKING -> R.string.quiet
        }
