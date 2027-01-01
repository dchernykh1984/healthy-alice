package com.dchernykh.healthyalice.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.dchernykh.healthyalice.mobile.ui.AssistantTheme
import com.dchernykh.healthyalice.mobile.ui.Tabs

class MainActivity : ComponentActivity() {
    private val app get() = application as AssistantApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AssistantTheme { Tabs(app) } }
    }

    /** The one moment when Android surely lets the app listen. */
    override fun onStart() {
        super.onStart()
        app.keepRunning()
        app.voice.lookAgain()
    }
}
