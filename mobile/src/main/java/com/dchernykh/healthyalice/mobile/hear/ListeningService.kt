package com.dchernykh.healthyalice.mobile.hear

import android.Manifest
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import com.dchernykh.healthyalice.mobile.AssistantApp
import com.dchernykh.healthyalice.mobile.Notices
import com.dchernykh.healthyalice.mobile.R
import com.dchernykh.healthyalice.mobile.settings.Microphone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps the app alive while it listens or plays, with the notification Android demands for it.
 *
 * Android lets an app begin to listen only while the owner looks at it, unless it is the phone's chosen assistant.
 * So after a restart or an update an app that is not falls deaf, and a notification asks for a tap.
 */
class ListeningService : Service() {
    private val scope: CoroutineScope = MainScope()
    private val app get() = application as AssistantApp
    private var listening: Job? = null

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        scope.launch {
            app.settings.choices
                .map { it.hearsRoom }
                .distinctUntilChanged()
                .drop(1)
                .collect { goOn() }
        }
        scope.launch {
            combine(app.ears.hearing, app.player.playing, ::Pair).distinctUntilChanged().collect { (hearing, track) ->
                Notices.show(this@ListeningService, Notices.LISTENING, notification(hearing, track?.title))
            }
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        when (intent?.action) {
            STOP -> app.session.stop()
            TURN_OFF -> app.settings.change { it.copy(listening = false) }
        }
        return if (goOn()) START_STICKY else START_NOT_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        scope.cancel()
        // One shown before Android refused the service would stay for good.
        Notices.remove(this, Notices.LISTENING)
        super.onDestroy()
    }

    private fun goOn(): Boolean {
        val listens = app.settings.choices.value.hearsRoom && mayRecord(this)
        if (!goForeground(listens)) {
            // Android has started this again behind the owner's back, and keeps the microphone to itself.
            Notices.askForTap(this)
            stopSelf()
            return false
        }
        if (!listens) {
            listening?.cancel()
            listening = null
        } else if (listening == null) {
            Notices.remove(this, Notices.TAP)
            listening = scope.launch { app.ears.listen() }
        }
        return true
    }

    /** False when Android does not let the app listen now. */
    private fun goForeground(listens: Boolean): Boolean {
        val playing = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        val notification =
            notification(
                app.ears.hearing.value,
                app.player.playing.value
                    ?.title,
            )
        val types = if (listens) playing or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else playing
        return try {
            startForeground(Notices.LISTENING.id, notification, types)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: ForegroundServiceStartNotAllowedException) {
            false
        }
    }

    private fun notification(
        hearing: Hearing,
        playing: String?,
    ): Notification =
        Notices
            .builder(this, Notices.LISTENING)
            .setContentTitle(playing ?: hearing.describe(this))
            .setContentText(if (playing == null) null else hearing.describe(this))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(action(STOP, R.string.quiet))
            .addAction(action(TURN_OFF, R.string.stop_listening))
            .build()

    private fun action(
        name: String,
        title: Int,
    ): NotificationCompat.Action {
        val intent = Intent(this, ListeningService::class.java).setAction(name)
        val pending = PendingIntent.getService(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Action(null, getString(title), pending)
    }

    companion object {
        private const val STOP = "stop"
        private const val TURN_OFF = "turn off"

        fun mayRecord(context: Context) =
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        private var isRunning = false

        /** Does nothing when it runs: whatever changes, it notices by itself. */
        fun start(context: Context) {
            if (isRunning) return
            try {
                context.startForegroundService(Intent(context, ListeningService::class.java))
            } catch (_: ForegroundServiceStartNotAllowedException) {
                Notices.askForTap(context)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ListeningService::class.java))
        }
    }
}

fun Hearing.describe(context: Context): String =
    when (this) {
        Hearing.Off -> context.getString(R.string.hearing_off)
        Hearing.Failed -> context.getString(R.string.hearing_failed)
        Hearing.WrongModel -> context.getString(R.string.hearing_wrong_model)
        is Hearing.Preparing -> context.getString(R.string.hearing_preparing, percent)
        is Hearing.On ->
            if (microphones.isEmpty()) {
                context.getString(R.string.hearing_deaf)
            } else {
                context.getString(R.string.hearing_on, microphones.sorted().joinToString { it.describe(context) })
            }
    }

fun Microphone.describe(context: Context): String =
    context.getString(
        when (this) {
            Microphone.PHONE -> R.string.microphone_phone
            Microphone.SPEAKER -> R.string.microphone_speaker
            Microphone.WATCH -> R.string.microphone_watch
        },
    )
