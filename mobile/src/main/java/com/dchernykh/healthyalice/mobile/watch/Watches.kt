package com.dchernykh.healthyalice.mobile.watch

import com.dchernykh.healthyalice.core.watch.WatchLink
import com.dchernykh.healthyalice.mobile.AssistantApp
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await
import java.io.File
import java.io.IOException

/** The watches with the assistant on them. Each says by itself which version it runs. */
class Watches(
    private val app: AssistantApp,
) {
    /** Sends [watchApp] to every watch that runs an older version than [newest]. Asks for the file only if one does. */
    suspend fun update(
        newest: Int,
        watchApp: () -> File,
    ) {
        val behind = versions().filterValues { it < newest }.keys
        if (behind.isEmpty()) return
        val file = watchApp()
        behind.forEach { send(file, it) }
    }

    private suspend fun versions(): Map<String, Int> =
        try {
            val items = Wearable.getDataClient(app).dataItems.await()
            val versions =
                items
                    .filter { it.uri.path == WatchLink.VERSION }
                    .associate {
                        it.uri.host.orEmpty() to
                            DataMapItem.fromDataItem(it).dataMap.getInt(WatchLink.VERSION_KEY)
                    }
            items.release()
            versions
        } catch (_: ApiException) {
            // This phone knows nothing of watches.
            emptyMap()
        }

    /**
     * shortcut: waits for the watch for as long as it takes. One that froze half way would put off every update until
     * this app starts anew; give the write the patience of FrameWriter when that is seen on a real watch.
     */
    private suspend fun send(
        file: File,
        watch: String,
    ) {
        val channels = Wearable.getChannelClient(app)
        try {
            val channel = channels.openChannel(watch, WatchLink.UPDATE).await()
            channels.getOutputStream(channel).await().use { out -> file.inputStream().use { it.copyTo(out) } }
        } catch (_: ApiException) {
            // Out of reach now. Tomorrow's look at the versions finds it again.
        } catch (_: IOException) {
            // It went out of reach half way, and the watch installs nothing that is not whole.
        }
    }
}
