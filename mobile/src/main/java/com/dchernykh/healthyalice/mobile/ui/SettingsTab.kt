package com.dchernykh.healthyalice.mobile.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dchernykh.healthyalice.mobile.AssistantApp
import com.dchernykh.healthyalice.mobile.BuildConfig
import com.dchernykh.healthyalice.mobile.R
import com.dchernykh.healthyalice.mobile.secrets.SecretStore
import com.dchernykh.healthyalice.mobile.settings.Microphone
import com.dchernykh.healthyalice.mobile.update.Update
import kotlinx.coroutines.launch

@Composable
internal fun SettingsTab(app: AssistantApp) =
    Page {
        val choices by app.settings.choices.collectAsStateWithLifecycle()
        Heading(R.string.microphones)
        Microphone.entries.forEach { microphone ->
            Choice(microphone.about, microphone in choices.microphones) { isOn ->
                app.settings.change {
                    it.copy(microphones = if (isOn) it.microphones + microphone else it.microphones - microphone)
                }
            }
        }
        if (Microphone.WATCH in choices.microphones) {
            Choice(
                R.string.watch_speaks,
                choices.watchSpeaks,
            ) { isOn -> app.settings.change { it.copy(watchSpeaks = isOn) } }
        }

        Heading(R.string.keys)
        Text(stringResource(R.string.keys_about))
        val model = app.harness.settings.model
        if (model.isChosen) Key(app.secrets, app.modelKey, stringResource(R.string.key_model, model.host))
        // The owner's own tools name the keys they need in the harness.
        app.harness.secrets.forEach { Key(app.secrets, SecretStore.ofTool(it), it) }
        if (app.updater.isOn) Key(app.secrets, SecretStore.UPDATES, stringResource(R.string.key_updates))

        Heading(R.string.updates)
        Updates(app)
    }

private val Microphone.about
    get() =
        when (this) {
            Microphone.PHONE -> R.string.microphone_phone_about
            Microphone.SPEAKER -> R.string.microphone_speaker_about
            Microphone.WATCH -> R.string.microphone_watch_about
        }

@Composable
private fun Choice(
    text: Int,
    isOn: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().toggleable(isOn, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The whole row is the button.
        Checkbox(isOn, onCheckedChange = null, Modifier.padding(12.dp))
        Text(stringResource(text))
    }
}

/** A key goes in and never comes out: the screen only says whether there is one. */
@Composable
private fun Key(
    secrets: SecretStore,
    name: String,
    title: String,
) {
    var typed by remember { mutableStateOf("") }
    var isKept by remember { mutableStateOf(secrets.isTyped(name)) }
    val state =
        when {
            isKept -> R.string.key_is_kept
            secrets.has(name) -> R.string.key_is_built_in
            else -> R.string.key_is_missing
        }
    val focus = LocalFocusManager.current

    fun keep(value: String?) {
        secrets.write(name, value)
        isKept = value != null
        typed = ""
        // The keyboard covers the button that comes next.
        focus.clearFocus()
    }

    OutlinedTextField(
        typed,
        onValueChange = { typed = it },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(title) },
        supportingText = { Text(stringResource(state)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        keyboardActions = KeyboardActions { if (typed.isNotBlank()) keep(typed) else focus.clearFocus() },
    )
    Row {
        Button(onClick = { keep(typed) }, enabled = typed.isNotBlank()) { Text(stringResource(R.string.save)) }
        if (isKept) TextButton(onClick = { keep(null) }) { Text(stringResource(R.string.forget)) }
    }
}

@Composable
private fun Updates(app: AssistantApp) {
    Text(stringResource(R.string.version, BuildConfig.VERSION_NAME))
    if (!app.updater.isOn) {
        Text(stringResource(R.string.updates_off))
        return
    }
    val update by app.updater.state.collectAsStateWithLifecycle()
    OutlinedButton(
        onClick = { app.scope.launch { app.updater.update() } },
        enabled = update != Update.LOOKING,
    ) { Text(stringResource(R.string.update_now)) }
    update.about?.let { Text(stringResource(it)) }
}

private val Update.about
    get() =
        when (this) {
            Update.UNKNOWN -> null
            Update.LOOKING -> R.string.update_looking
            Update.NEWEST -> R.string.update_newest
            Update.INSTALLING -> R.string.update_installing
            Update.NO_ACCESS -> R.string.update_no_access
            Update.FAILED -> R.string.update_failed
        }
