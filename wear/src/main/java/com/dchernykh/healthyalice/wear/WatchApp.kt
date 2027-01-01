package com.dchernykh.healthyalice.wear

import android.app.Application
import com.dchernykh.healthyalice.core.watch.WatchLink
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable

class WatchApp : Application() {
    /** Tells the phone which version runs here, so that it knows when to send a newer one. */
    override fun onCreate() {
        super.onCreate()
        val version = PutDataMapRequest.create(WatchLink.VERSION)
        version.dataMap.putInt(WatchLink.VERSION_KEY, BuildConfig.VERSION_CODE)
        Wearable.getDataClient(this).putDataItem(version.asPutDataRequest())
    }
}
