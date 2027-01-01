package com.dchernykh.healthyalice.mobile.assist

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import com.dchernykh.healthyalice.mobile.AssistantApp
import com.dchernykh.healthyalice.mobile.MainActivity
import com.dchernykh.healthyalice.mobile.hear.Hearing

/**
 * Makes the app fit to be chosen as the phone's assistant.
 *
 * Besides the button that calls it, this is what lets it listen again by itself after the phone restarts and after
 * the app updates: Android starts this service, and trusts it with the microphone.
 */
class PhoneAssistant : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        (application as AssistantApp).keepRunning()
    }

    companion object {
        fun isChosen(context: Context) = isActiveService(context, ComponentName(context, PhoneAssistant::class.java))
    }
}

class PhoneAssistantSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = CallSession(this)
}

/** The owner held the button: the next phrase needs no name. */
private class CallSession(
    context: Context,
) : VoiceInteractionSession(context) {
    override fun onCreate() {
        super.onCreate()
        setUiEnabled(false)
    }

    override fun onShow(
        args: Bundle?,
        showFlags: Int,
    ) {
        super.onShow(args, showFlags)
        val app = context.applicationContext as AssistantApp
        if (app.ears.hearing.value is Hearing.On) {
            app.session.call()
        } else {
            startAssistantActivity(Intent(context, MainActivity::class.java))
        }
        hide()
    }
}
