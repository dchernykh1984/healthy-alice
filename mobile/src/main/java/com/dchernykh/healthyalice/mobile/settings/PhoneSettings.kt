package com.dchernykh.healthyalice.mobile.settings

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class Microphone {
    PHONE,

    /** That of a loudspeaker or a headset connected over Bluetooth. */
    SPEAKER,
    WATCH,
}

data class Choices(
    /** Whether the owner wants the assistant to listen at all, which outlives a reboot and an update. */
    val listening: Boolean,
    val microphones: Set<Microphone>,
    /** Whether an answer to the watch is said by the watch, or by the phone. */
    val watchSpeaks: Boolean,
) {
    /** The watch listens by itself, when it is tapped. */
    val hearsRoom get() = listening && microphones.any { it != Microphone.WATCH }
}

/** What the owner chose on this phone, as opposed to in the harness. */
class PhoneSettings(
    context: Context,
) {
    private val stored = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val current =
        MutableStateFlow(
            Choices(
                listening = stored.getBoolean(LISTENING, false),
                microphones =
                    Microphone.entries
                        // A speaker's microphone costs the sound of its music, so it waits to be asked for.
                        .filter { stored.getBoolean(it.name, it != Microphone.SPEAKER) }
                        .toSet(),
                watchSpeaks = stored.getBoolean(WATCH_SPEAKS, true),
            ),
        )
    val choices: StateFlow<Choices> = current.asStateFlow()

    fun change(edit: (Choices) -> Choices) {
        val changed = edit(current.value)
        stored.edit {
            putBoolean(LISTENING, changed.listening)
            Microphone.entries.forEach { putBoolean(it.name, it in changed.microphones) }
            putBoolean(WATCH_SPEAKS, changed.watchSpeaks)
        }
        current.value = changed
    }

    private companion object {
        const val LISTENING = "listening"
        const val WATCH_SPEAKS = "watchSpeaks"
    }
}
