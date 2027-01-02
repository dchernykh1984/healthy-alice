package com.dchernykh.healthyalice.mobile

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat

/** Every notification the app shows. */
enum class Notices(
    val id: Int,
    private val title: Int,
    private val importance: Int,
) {
    LISTENING(1, R.string.channel_listening, NotificationManager.IMPORTANCE_LOW),
    TAP(2, R.string.channel_tap, NotificationManager.IMPORTANCE_DEFAULT),
    REMINDER(3, R.string.channel_reminder, NotificationManager.IMPORTANCE_HIGH),
    ;

    companion object {
        fun createChannels(context: Context) =
            context
                .getSystemService(NotificationManager::class.java)
                .createNotificationChannels(
                    entries.map { NotificationChannel(it.name, context.getString(it.title), it.importance) },
                )

        fun builder(
            context: Context,
            notice: Notices,
        ): NotificationCompat.Builder {
            val open = Intent(context, MainActivity::class.java)
            return NotificationCompat
                .Builder(context, notice.name)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE))
        }

        /** [tag] keeps apart several of one kind. Shows nothing when the owner does not want notifications. */
        fun show(
            context: Context,
            notice: Notices,
            notification: Notification,
            tag: String? = null,
        ) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val mayShow =
                Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            if (mayShow) manager.notify(tag, notice.id, notification)
        }

        fun remove(
            context: Context,
            notice: Notices,
        ) = context.getSystemService(NotificationManager::class.java).cancel(notice.id)

        /** Android keeps the microphone from an app its owner does not look at. */
        fun askForTap(context: Context) =
            show(
                context,
                TAP,
                builder(context, TAP)
                    .setContentTitle(context.getString(R.string.tap_to_listen))
                    .setContentText(context.getString(R.string.tap_to_listen_why))
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .build(),
            )
    }
}
