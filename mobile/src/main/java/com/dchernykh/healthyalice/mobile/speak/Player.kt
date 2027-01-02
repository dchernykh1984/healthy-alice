package com.dchernykh.healthyalice.mobile.speak

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import com.dchernykh.healthyalice.core.music.Music
import com.dchernykh.healthyalice.core.music.Playlist
import com.dchernykh.healthyalice.core.music.Track
import com.dchernykh.healthyalice.core.music.Turn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException

/** Plays what the tools found. Called from any thread; everything happens on the main one. */
class Player(
    context: Context,
    /** Nothing of what was found can be played. */
    private val onNothingPlays: () -> Unit,
) : Music {
    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val awake =
        context
            .getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "${context.packageName}:player")
            .apply { setReferenceCounted(false) }

    private val mutablePlaying = MutableStateFlow<Track?>(null)

    /** What is on, paused or not. */
    val playing: StateFlow<Track?> = mutablePlaying.asStateFlow()
    override val isOn get() = playing.value != null

    private val mutablePlays = MutableStateFlow(false)

    /** Whether it is on and not on pause. A talk or a phone call may silence it for a while. */
    val plays: StateFlow<Boolean> = mutablePlays.asStateFlow()

    private var playlist: Playlist? = null
    private var sounding: MediaPlayer? = null
    private var isReady = false
    private val again = Runnable(::open)
    private val settled = Runnable { playlist?.settled() }

    /** Android waits for a silent server as long as it takes, and for one that refuses half a minute. */
    private val late = Runnable { playlist?.let { follow(it.broke()) } }

    private var isPaused = false
    private var isHeld = false
    private var isInterrupted = false

    private val sound =
        AudioAttributes
            .Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

    private val musicFocus =
        AudioFocusRequest
            .Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(sound)
            .setWillPauseWhenDucked(true)
            .setAcceptsDelayedFocusGain(true)
            .setOnAudioFocusChangeListener(::onFocus, main)
            .build()

    /** Quiets other apps while the owner and the assistant talk. */
    private val talkFocus =
        AudioFocusRequest
            .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).build())
            .build()

    override fun play(
        tracks: List<Track>,
        continues: Boolean,
    ) = onMain {
        playlist = Playlist(tracks, continues)
        claimSound()
        open()
    }

    override fun pause() =
        onMain {
            isPaused = true
            soundOrNot()
        }

    override fun resume() =
        onMain {
            if (playlist == null) return@onMain
            claimSound()
            if (sounding == null) open() else soundOrNot()
        }

    /** One that is alone goes on as it is. */
    override fun next() =
        onMain {
            val turn = playlist?.next() ?: return@onMain resume()
            claimSound()
            follow(turn)
        }

    override fun stop() = onMain(::close)

    override fun hold(held: Boolean) =
        onMain {
            if (held == isHeld) return@onMain
            isHeld = held
            if (held) audio.requestAudioFocus(talkFocus) else audio.abandonAudioFocusRequest(talkFocus)
            soundOrNot()
        }

    /** The owner wants to hear it now, whatever has silenced it before. During a phone call it waits for the end. */
    private fun claimSound() {
        isPaused = false
        // shortcut: Android 15 refuses this to an app in the background that is not the phone's assistant, and the
        // music then gives way to no other app and no call; ask once more when the app is opened, if somebody minds.
        isInterrupted = audio.requestAudioFocus(musicFocus) == AudioManager.AUDIOFOCUS_REQUEST_DELAYED
    }

    private fun open() {
        release()
        val playlist = playlist ?: return
        mutablePlaying.value = playlist.track
        val next = MediaPlayer()
        sounding = next
        next.setAudioAttributes(sound)
        next.setOnPreparedListener {
            isReady = true
            main.removeCallbacks(late)
            main.postDelayed(settled, SETTLED_MS)
            soundOrNot()
        }
        next.setOnInfoListener { _, what, _ ->
            if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) main.removeCallbacks(late)
            // A recording is waited for: it would not go on from where it was.
            if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START && playlist.track.isLive) {
                main.postDelayed(late, PATIENCE_MS)
            }
            true
        }
        next.setOnCompletionListener { follow(playlist.ended()) }
        next.setOnErrorListener { _, _, _ ->
            follow(playlist.broke())
            true
        }
        try {
            next.setDataSource(playlist.track.url)
            next.prepareAsync()
            main.postDelayed(late, PATIENCE_MS)
        } catch (_: IOException) {
            follow(playlist.broke())
        }
        soundOrNot()
    }

    private fun follow(turn: Turn) {
        when (turn) {
            Turn.OPEN -> open()
            Turn.OPEN_LATER -> {
                release()
                main.postDelayed(again, TRY_AGAIN_MS)
            }
            Turn.OVER -> close()
            Turn.NOTHING_PLAYS -> {
                close()
                onNothingPlays()
            }
        }
    }

    private fun release() {
        listOf(again, settled, late).forEach(main::removeCallbacks)
        sounding?.release()
        sounding = null
        isReady = false
    }

    private fun close() {
        release()
        playlist = null
        mutablePlaying.value = null
        audio.abandonAudioFocusRequest(musicFocus)
        soundOrNot()
    }

    // Called after every change of what it looks at. Nobody knows how long the music plays, so the lock has no timeout.
    @SuppressLint("WakelockTimeout")
    private fun soundOrNot() {
        mutablePlays.value = playlist != null && !isPaused
        // With its screen off the phone would fall asleep between two tries of a station, or while the model thinks.
        if (isHeld || plays.value) awake.acquire() else awake.release()
        // A station goes on without us. Read in silence it costs traffic, and is late when its turn comes again.
        if (isPaused && playlist?.track?.isLive == true) return release()
        val current = sounding?.takeIf { isReady } ?: return
        when {
            !isPaused && !isHeld && !isInterrupted -> current.start()
            current.isPlaying -> current.pause()
        }
    }

    private fun onFocus(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> isInterrupted = false
            // Another app plays now, and for long. "Go on" brings ours back.
            AudioManager.AUDIOFOCUS_LOSS -> isPaused = true
            else -> isInterrupted = true
        }
        soundOrNot()
    }

    private fun onMain(action: () -> Unit) {
        main.post(action)
    }

    private companion object {
        const val TRY_AGAIN_MS = 10_000L
        const val SETTLED_MS = 5_000L
        const val PATIENCE_MS = 15_000L
    }
}
