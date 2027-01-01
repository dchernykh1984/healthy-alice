package com.dchernykh.healthyalice.mobile

import android.app.Application
import android.content.res.AssetManager
import com.dchernykh.healthyalice.core.harness.Harness
import com.dchernykh.healthyalice.core.harness.HarnessFiles

class AssistantApp : Application() {
    val harness: Harness by lazy { Harness.load(AssetFiles(assets)) }
}

/** The harness as it was packed into the app. */
private class AssetFiles(
    private val assets: AssetManager,
) : HarnessFiles {
    override fun read(path: String) = assets.open(path).bufferedReader().use { it.readText() }

    override fun list(folder: String) = assets.list(folder).orEmpty().toList()
}
