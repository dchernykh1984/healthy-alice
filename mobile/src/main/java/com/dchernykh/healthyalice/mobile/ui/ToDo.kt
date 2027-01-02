package com.dchernykh.healthyalice.mobile.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dchernykh.healthyalice.mobile.AssistantApp
import com.dchernykh.healthyalice.mobile.R
import com.dchernykh.healthyalice.mobile.assist.PhoneAssistant
import com.dchernykh.healthyalice.mobile.hear.ListeningService
import com.dchernykh.healthyalice.mobile.secrets.SecretStore
import com.dchernykh.healthyalice.mobile.update.Update

/** What is still missing, each with the button that leads there. Empty when all is well. */
@Composable
internal fun ToDo(
    app: AssistantApp,
    onSettings: () -> Unit,
) {
    // The owner comes back from the phone's settings: look again.
    var looks by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { looks++ }
    val canSpeak by app.voice.canSpeak.collectAsStateWithLifecycle()
    val update by app.updater.state.collectAsStateWithLifecycle()
    val choices by app.settings.choices.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val missing =
        remember(looks, canSpeak, update, choices) {
            listOfNotNull(
                Missing(R.string.todo_model).takeUnless { app.harness.settings.model.isChosen },
                Missing(R.string.todo_model_key, R.string.type_key, onSettings)
                    .takeIf { app.harness.settings.model.isChosen && !app.secrets.has(SecretStore.MODEL) },
                Missing(R.string.todo_voice, R.string.install_voice) { context.open(TTS_SETTINGS) }
                    .takeIf { canSpeak == false },
                // Allowed once, and taken away since.
                Missing(R.string.microphone_refused, R.string.allow) {
                    context.open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, context.itself)
                }.takeIf { choices.listening && !ListeningService.mayRecord(context) },
                // Its settings, and not the question: Android does not put that one a third time.
                Missing(R.string.todo_notifications, R.string.allow) {
                    context.open(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                }.takeUnless { context.mayNotify() },
                Missing(R.string.todo_assistant, R.string.choose) { context.open(Settings.ACTION_VOICE_INPUT_SETTINGS) }
                    .takeUnless { PhoneAssistant.isChosen(context) },
                Missing(R.string.todo_battery, R.string.allow) { context.askToStayAwake() }
                    .takeUnless { context.staysAwake() },
                Missing(R.string.todo_updates, R.string.allow) {
                    context.open(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, context.itself)
                }.takeIf { app.updater.isOn && !context.packageManager.canRequestPackageInstalls() },
                Missing(R.string.update_no_access, R.string.tab_settings, onSettings)
                    .takeIf { update == Update.NO_ACCESS },
            )
        }
    if (missing.isEmpty()) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.to_do), style = MaterialTheme.typography.titleMedium)
            missing.forEach { step ->
                Text(stringResource(step.what), Modifier.padding(top = 8.dp))
                if (step.button != null) TextButton(step.onClick) { Text(stringResource(step.button)) }
            }
        }
    }
}

private class Missing(
    val what: Int,
    val button: Int? = null,
    val onClick: () -> Unit = {},
)

private const val TTS_SETTINGS = "com.android.settings.TTS_SETTINGS"

private fun Context.mayNotify() =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

private fun Context.staysAwake() =
    getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

/** A phone's maker may have left a screen of settings out; the front page of the settings is always there. */
private fun Context.open(
    settings: String,
    about: Uri? = null,
) = try {
    startActivity(Intent(settings, about).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
} catch (_: ActivityNotFoundException) {
    startActivity(Intent(Settings.ACTION_SETTINGS))
}

// An assistant that falls asleep is no assistant, and this app is not on Google Play, whose rule this is.
@SuppressLint("BatteryLife")
private fun Context.askToStayAwake() = open(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, itself)

private val Context.itself get() = "package:$packageName".toUri()
