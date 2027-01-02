package com.dchernykh.healthyalice.mobile.update

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.dchernykh.healthyalice.core.talk.Phase
import com.dchernykh.healthyalice.mobile.AssistantApp
import java.util.concurrent.TimeUnit

/** Looks for a new version once a day, when the network costs nothing and nobody is being spoken or played to. */
class UpdateWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = applicationContext as AssistantApp
        val isBusy = { app.session.talk.value.phase != Phase.IDLE || app.player.plays.value }
        return if (!isBusy() && app.updater.update(isBusy)) Result.success() else Result.retry()
    }

    companion object {
        private const val NAME = "update"

        fun schedule(app: AssistantApp) {
            val work = WorkManager.getInstance(app)
            if (!app.updater.isOn) {
                work.cancelUniqueWork(NAME)
                return
            }
            val network = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()
            val daily = PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.DAYS).setConstraints(network).build()
            work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, daily)
        }
    }
}
