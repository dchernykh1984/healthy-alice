package com.dchernykh.healthyalice.mobile.hear

import android.Manifest
import android.app.ActivityManager
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import com.dchernykh.healthyalice.core.talk.dutyOf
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
import kotlinx.coroutines.launch

/**
 * Keeps the app alive while it listens or plays, with the notification Android demands for it. Ends by itself.
 *
 * Android lets an app begin to listen only while the owner looks at it, unless it is the phone's chosen assistant.
 * So after a restart or an update an app that is not falls deaf, and a notification asks for a tap.
 */
class ListeningService : Service() {
    private val scope: CoroutineScope = MainScope()
    private val app get() = application as AssistantApp
    private var listening: Job? = null
    private var lastStart = 0

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        scope.launch { app.work.collect { goOn() } }
        scope.launch {
            combine(app.ears.hearing, app.player.playing, ::Pair).distinctUntilChanged().collect { (hearing, track) ->
                val hears = hearing is Hearing.On && hearing.microphones.isNotEmpty()
                if (hears) Notices.remove(this@ListeningService, Notices.TAP)
                Notices.show(this@ListeningService, Notices.LISTENING, notification(hearing, track?.title))
            }
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        lastStart = startId
        when (intent?.action) {
            STOP -> app.session.stop()
            TURN_OFF -> app.settings.change { it.copy(listening = false) }
        }
        return if (goOn()) START_STICKY else START_NOT_STICKY
    }

    override fun onDestroy() {
        isContent = false
        scope.cancel()
        // One shown before Android refused the service would stay for good.
        Notices.remove(this, Notices.LISTENING)
        super.onDestroy()
    }

    private fun goOn(): Boolean {
        val duty = dutyOf(app.settings.choices.value.hearsRoom, app.player.isOn, ::comeForward)
        if (!duty.listens) {
            listening?.cancel()
            listening = null
        } else if (listening == null) {
            listening = scope.launch { app.ears.listen() }
        }
        when {
            duty.asksForTap -> Notices.askForTap(this)
            // While it listens, the notice goes with the first sound: Android 12 and 13 do not refuse the microphone,
            // they silence it.
            !duty.listens -> Notices.remove(this, Notices.TAP)
        }
        isContent = duty.goesOn && !duty.asksForTap
        // Asked to start once more meanwhile, it does not stop, and looks again.
        if (!duty.goesOn && stopSelfResult(lastStart)) scope.cancel()
        return duty.goesOn
    }

    /** False when Android does not let the app do it now. */
    private fun comeForward(listens: Boolean): Boolean {
        // Asked once more in the background, Android would refuse what it has allowed. Of an app with its use of the
        // battery restricted it takes that back, and ends the app if it is not asked for again after the next start.
        if (listens && listening != null && isInForeground()) return true
        if (listens && !mayRecord(this)) return false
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

    // An app still learns it of its own services. Their type does not tell: Android 12 and 13 leave it as it was.
    @Suppress("DEPRECATION")
    private fun isInForeground() =
        getSystemService(ActivityManager::class.java)
            .getRunningServices(Int.MAX_VALUE)
            .any { it.foreground && it.service.className == ListeningService::class.java.name }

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

        /** It runs, and Android has allowed it all it asked for. */
        private var isContent = false

        /** Even when it runs: a microphone Android has silenced gives sound again after a start from the screen. */
        fun start(app: AssistantApp) {
            try {
                app.startForegroundService(Intent(app, ListeningService::class.java))
            } catch (_: ForegroundServiceStartNotAllowedException) {
                if (!isContent && app.settings.choices.value.hearsRoom) Notices.askForTap(app)
            }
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
