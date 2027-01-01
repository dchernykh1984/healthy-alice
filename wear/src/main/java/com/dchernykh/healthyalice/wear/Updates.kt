package com.dchernykh.healthyalice.wear

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.SessionParams
import android.os.Build
import com.dchernykh.healthyalice.core.watch.WatchLink
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import java.io.IOException
import java.io.InputStream

/** Installs the newer version of this app that the phone sends. */
class UpdateListener : WearableListenerService() {
    override fun onChannelOpened(channel: ChannelClient.Channel) {
        if (channel.path != WatchLink.UPDATE) return
        runBlocking {
            try {
                val app = Wearable.getChannelClient(this@UpdateListener).getInputStream(channel).await()
                app.use(::install)
            } catch (_: IOException) {
                // Cut off half way. The phone finds the old version here tomorrow and sends the app again.
            } catch (_: ApiException) {
                // The same, noticed by another part of the link.
            }
        }
    }

    /** Android itself refuses a file that another key has signed. */
    private fun install(app: InputStream) {
        val installer = packageManager.packageInstaller
        val params = SessionParams(SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(packageName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.setRequireUserAction(SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            try {
                session.openWrite("app", 0, -1).use { out ->
                    app.copyTo(out)
                    session.fsync(out)
                }
                session.commit(result(id))
            } catch (e: IOException) {
                session.abandon()
                throw e
            }
        }
    }

    private fun result(id: Int): IntentSender {
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(this, id, Intent(this, InstallReceiver::class.java), mutable).intentSender
    }
}

/**
 * Hears what came of an installation, and that the app has been replaced. The second wakes the new version up, and
 * [WatchApp] tells the phone about it.
 */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS)
        if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) return
        // Seen only while the app is open. Once the owner has allowed this app to install, Android asks no more.
        @Suppress("DEPRECATION")
        val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
        context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
