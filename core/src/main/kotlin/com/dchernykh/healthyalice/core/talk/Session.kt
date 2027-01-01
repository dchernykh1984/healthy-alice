package com.dchernykh.healthyalice.core.talk

import com.dchernykh.healthyalice.core.music.Music
import com.dchernykh.healthyalice.core.speech.Spoken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock

enum class Phase {
    IDLE,

    /** The name was said, or a question was asked: the next phrase is for the assistant. */
    WAITING,
    THINKING,
    SPEAKING,
}

/** What the screen shows. The words are those of the last exchange and live in memory only. */
data class Talk(
    val phase: Phase = Phase.IDLE,
    val asked: String = "",
    val answered: String = "",
)

/** What comes of a command. */
data class Reply(
    val text: String,
    /** Why nothing came of it, in the words of whoever refused. Null when all went well. Never said aloud. */
    val trouble: String? = null,
)

/** Says a text aloud, on the phone or on the watch, and returns when it has been said. */
fun interface Speaker {
    suspend fun say(text: String)
}

interface Voice : Speaker {
    /** A short sound that says: your name for me was heard, go on. */
    fun signal()
}

/**
 * Who speaks when: the owner, the assistant, the music and the reminders, one at a time.
 *
 * All of it is called on the one thread [scope] runs on.
 */
class Session(
    private val scope: CoroutineScope,
    private val attention: Attention,
    private val answer: suspend (String) -> Reply,
    private val voice: Voice,
    private val music: Music,
    private val clock: Clock,
) {
    private val mutableTalk = MutableStateFlow(Talk())
    val talk: StateFlow<Talk> = mutableTalk.asStateFlow()

    private val floor = Mutex()
    private var speaking: Job? = null
    private var waiting: Job? = null

    /**
     * While the assistant thinks or speaks, a room has only one thing to say to it: "stop". Its own voice reaches
     * the microphones too, and it must not obey itself.
     */
    private val isBusy get() = talk.value.phase == Phase.THINKING || talk.value.phase == Phase.SPEAKING

    /** What a microphone of the room has made out of a phrase that is still going on. */
    fun hearSoFar(phrase: String) {
        when {
            attention.isStop(phrase) -> stop()
            isBusy -> Unit
            talk.value.phase == Phase.WAITING || attention.isCalledIn(phrase) -> waitForPhrase()
        }
    }

    /** A whole phrase a microphone of the room heard. */
    fun hear(
        phrase: String,
        beganMs: Long,
    ) {
        if (isBusy) {
            if (attention.isStop(phrase)) stop()
            return
        }
        val now = clock.millis()
        when (val heard = attention.hear(phrase, now, beganMs)) {
            Heard.NotForMe -> if (!attention.isWaiting(now)) fallSilent()
            Heard.Stop -> stop()
            is Heard.Command -> ask(heard.text)
            Heard.Called -> {
                voice.signal()
                waitForPhrase()
            }
        }
    }

    /** The owner called by hand: a button instead of the name. */
    fun call() {
        if (isBusy) stop()
        voice.signal()
        attention.waitForAnswer(clock.millis())
        waitForPhrase()
    }

    /** Answers a [command] in place of whatever is being answered now. The job ends when the answer has been said. */
    fun ask(
        command: String,
        speaker: Speaker = voice,
    ): Job {
        speaking?.cancel()
        // Who asked on the watch is answered there, and the room has not heard the question back.
        return takeFloor(speaker, mayAskBack = speaker === voice) {
            enter(Talk(Phase.THINKING, asked = command))
            answer(command)
        }
    }

    /** Says a reminder as soon as the assistant has finished what it is saying. */
    fun announce(text: String): Job =
        takeFloor(voice, mayAskBack = false) {
            enter(Talk(Phase.THINKING))
            Reply(text)
        }

    /** Be quiet, whatever it is. */
    fun stop() {
        speaking?.cancel()
        music.stop()
        fallSilent()
    }

    private fun takeFloor(
        speaker: Speaker,
        mayAskBack: Boolean,
        reply: suspend () -> Reply,
    ): Job =
        scope.launch {
            floor.withLock {
                speaking = currentCoroutineContext().job
                waiting?.cancel()
                var asksBack = false
                try {
                    val reply = reply()
                    val spoken = Spoken.clean(reply.text)
                    enter(talk.value.copy(phase = Phase.SPEAKING, answered = spoken))
                    speaker.say(spoken)
                    // The room, and a speaker on Bluetooth even more so, falls silent a little later.
                    delay(ECHO_MS)
                    asksBack = mayAskBack && reply.trouble == null && spoken.endsWith('?')
                } finally {
                    if (!asksBack) enter(talk.value.copy(phase = Phase.IDLE))
                }
                if (asksBack) {
                    attention.waitForAnswer(clock.millis())
                    waitForPhrase()
                }
            }
        }

    /** The music keeps silent while the owner speaks; if nothing comes of it, it goes on. */
    private fun waitForPhrase() {
        enter(talk.value.copy(phase = Phase.WAITING))
        waiting?.cancel()
        waiting =
            scope.launch {
                delay(Attention.WINDOW.toMillis())
                fallSilent()
            }
    }

    private fun fallSilent() {
        waiting?.cancel()
        if (talk.value.phase == Phase.WAITING) enter(talk.value.copy(phase = Phase.IDLE))
    }

    private fun enter(next: Talk) {
        mutableTalk.update { next }
        music.hold(next.phase != Phase.IDLE)
    }

    private companion object {
        const val ECHO_MS = 300L
    }
}
