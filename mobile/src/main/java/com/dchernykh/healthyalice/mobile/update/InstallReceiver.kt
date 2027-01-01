package com.dchernykh.healthyalice.mobile.update

import android.app.ActivityManager.RunningAppProcessInfo
import android.app.ActivityManager.getMyMemoryState
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import com.dchernykh.healthyalice.mobile.AssistantApp
import com.dchernykh.healthyalice.mobile.Notices
import com.dchernykh.healthyalice.mobile.R

/** What came of installing an update. Of a success there is nobody to hear: Android has ended the old app. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                IntentCompat
                    .getParcelableExtra(
                        intent,
                        Intent.EXTRA_INTENT,
                        Intent::class.java,
                    )?.let { ask(context, it) }
            PackageInstaller.STATUS_SUCCESS -> Unit
            else -> (context.applicationContext as AssistantApp).updater.notInstalled()
        }
    }

    /** Until the owner has allowed the app to install, Android wants their own word for every version. */
    private fun ask(
        context: Context,
        confirm: Intent,
    ) {
        val itself = RunningAppProcessInfo().also(::getMyMemoryState)
        if (itself.importance == RunningAppProcessInfo.IMPORTANCE_FOREGROUND) {
            // They look at the app right now.
            context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val notification =
            Notices
                .builder(context, Notices.TAP)
                .setContentTitle(context.getString(R.string.update_ready))
                .setContentText(context.getString(R.string.update_ready_why))
                .setContentIntent(PendingIntent.getActivity(context, 1, confirm, flags))
                .setAutoCancel(true)
                .build()
        Notices.show(context, Notices.TAP, notification, tag = "update")
    }
}
