package com.dchernykh.healthyalice.mobile

import android.app.Application
import android.content.res.AssetManager
import android.content.res.Configuration
import com.dchernykh.healthyalice.core.harness.Harness
import com.dchernykh.healthyalice.core.harness.HarnessFiles
import com.dchernykh.healthyalice.core.harness.WebTool
import com.dchernykh.healthyalice.core.memory.Memory
import com.dchernykh.healthyalice.core.memory.MemoryFile
import com.dchernykh.healthyalice.core.model.ChatModel
import com.dchernykh.healthyalice.core.model.ModelException
import com.dchernykh.healthyalice.core.model.ModelTrouble
import com.dchernykh.healthyalice.core.music.ControlMusic
import com.dchernykh.healthyalice.core.net.PlatformHttp
import com.dchernykh.healthyalice.core.speech.SpeechModelFolder
import com.dchernykh.healthyalice.core.talk.Assistant
import com.dchernykh.healthyalice.core.talk.Attention
import com.dchernykh.healthyalice.core.talk.Reply
import com.dchernykh.healthyalice.core.talk.Session
import com.dchernykh.healthyalice.core.tools.Forget
import com.dchernykh.healthyalice.core.tools.Remember
import com.dchernykh.healthyalice.core.tools.Remind
import com.dchernykh.healthyalice.core.tools.Tool
import com.dchernykh.healthyalice.mobile.hear.Ears
import com.dchernykh.healthyalice.mobile.hear.ListeningService
import com.dchernykh.healthyalice.mobile.remind.Reminders
import com.dchernykh.healthyalice.mobile.secrets.SecretStore
import com.dchernykh.healthyalice.mobile.settings.PhoneSettings
import com.dchernykh.healthyalice.mobile.speak.PhoneVoice
import com.dchernykh.healthyalice.mobile.speak.Player
import com.dchernykh.healthyalice.mobile.update.UpdateWorker
import com.dchernykh.healthyalice.mobile.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import androidx.work.Configuration as WorkConfiguration

/** Holds the parts of the assistant together. Each is made when it is first needed, and there is one of each. */
class AssistantApp :
    Application(),
    WorkConfiguration.Provider {
    val harness: Harness by lazy { Harness.load(AssetFiles(assets)) }

    /** Who speaks when is decided on the main thread, one thing after another; the work itself is not done there. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val settings by lazy { PhoneSettings(this) }
    val modelKey by lazy { SecretStore.ofModel(harness.settings.model.host) }
    val secrets by lazy {
        SecretStore(this, mapOf(modelKey to BuildConfig.LLM_API_KEY).filterValues { it.isNotEmpty() })
    }
    val http = PlatformHttp()
    val speechModel by lazy { SpeechModelFolder(File(noBackupFilesDir, "speech"), harness.settings.speech, http) }

    val memory by lazy {
        MemoryFile(File(filesDir, "memory.json")) {
            mutableKept.value = it
            reminders.setAlarm(it)
        }.also { mutableKept.value = it.memory }
    }
    private val mutableKept = MutableStateFlow(Memory())

    /** What is kept, for the screen. */
    val kept: StateFlow<Memory> = mutableKept.asStateFlow()

    val reminders by lazy { Reminders(this) }
    val ears by lazy { Ears(this) }
    val voice by lazy { PhoneVoice(this, language) }
    val updater by lazy { Updater(this) }
    val player: Player by lazy { Player(this) { session.announce(spoken(R.string.nothing_plays)) } }

    /** Whether there is something to hear and something to play: now, and each time that changes. */
    val work by lazy {
        combine(settings.choices, player.playing) { choices, track -> choices.hearsRoom to (track != null) }
            .distinctUntilChanged()
    }

    private val language by lazy { Locale.forLanguageTag(harness.settings.language) }

    val attention get() = Attention(harness.settings.alsoHeardAs + harness.settings.name, harness.settings.stopWords)

    private val assistant by lazy {
        val tools: List<Tool> =
            listOf(Remember(memory), Forget(memory), Remind(memory, PhoneClock), ControlMusic(player)) +
                harness.tools.map { tool -> WebTool(tool, http, player) { secrets.read(SecretStore.ofTool(it)) } }
        val model = ChatModel(harness.settings.model, http) { secrets.read(modelKey) }
        Assistant(harness.instructions, model, tools, memory::memory, PhoneClock)
    }

    val session: Session by lazy { Session(scope, attention, ::answer, voice, player, PhoneClock) }

    /**
     * What looks for a new version every day keeps a file of its own. On a full phone it would end the app instead.
     *
     * shortcut: a look that ends while there is no space at all still ends the app, once a day at most, on a thread of
     * the library's own; give it an executor that lives through that when it is seen on a real phone.
     */
    override val workManagerConfiguration
        get() = WorkConfiguration.Builder().setInitializationExceptionHandler { }.build()

    override fun onCreate() {
        super.onCreate()
        Notices.createChannels(this)
        // A forced stop loses the alarm, and a new phone is given the memory without it.
        reminders.setAlarm(memory.memory)
        UpdateWorker.schedule(this)
        scope.launch {
            // What was so before is for the screen and for [PhoneAssistant] to go on with: an app that Android woke up
            // for an alarm is not allowed to listen.
            work.drop(1).collect { keepRunning() }
        }
    }

    /** Runs the service that listens and plays when there is something to hear or to play. It ends by itself. */
    fun keepRunning() {
        if (settings.choices.value.hearsRoom || player.isOn) ListeningService.start(this)
    }

    /** A text the assistant says by itself, in the language of the assistant and not of the phone. */
    fun spoken(text: Int): String {
        val configuration = Configuration(resources.configuration).apply { setLocale(language) }
        return createConfigurationContext(configuration).getString(text)
    }

    /**
     * The network cannot be interrupted, so a question the owner took back is left to end by itself: its answer
     * comes to nobody, and [Assistant] does nothing more for it.
     */
    private suspend fun answer(command: String): Reply {
        val thinking = scope.async(Dispatchers.IO) { runInterruptible { assistant.answer(command) } }
        return try {
            Reply(thinking.await())
        } catch (e: ModelException) {
            Reply(spoken(e.trouble.explanation), trouble = e.details)
        } finally {
            thinking.cancel()
        }
    }
}

private val ModelTrouble.explanation
    get() =
        when (this) {
            ModelTrouble.NOT_CHOSEN -> R.string.model_not_chosen
            ModelTrouble.NO_KEY -> R.string.model_no_key
            ModelTrouble.KEY_REFUSED -> R.string.model_key_refused
            ModelTrouble.LIMIT_REACHED -> R.string.model_limit_reached
            ModelTrouble.NO_ANSWER -> R.string.model_no_answer
            ModelTrouble.QUESTION_REFUSED -> R.string.model_question_refused
            ModelTrouble.DECLINED -> R.string.model_declined
            ModelTrouble.UNEXPECTED_ANSWER -> R.string.model_unexpected_answer
        }

/** The harness as it was packed into the app. */
private class AssetFiles(
    private val assets: AssetManager,
) : HarnessFiles {
    override fun read(path: String) = assets.open(path).bufferedReader().use { it.readText() }

    override fun list(folder: String) = assets.list(folder).orEmpty().toList()
}

/** The platform's own clock keeps the time zone it was made in; an owner who flies somewhere takes this one along. */
private object PhoneClock : Clock() {
    override fun getZone(): ZoneId = ZoneId.systemDefault()

    override fun withZone(zone: ZoneId): Clock = system(zone)

    override fun instant(): Instant = Instant.now()
}
