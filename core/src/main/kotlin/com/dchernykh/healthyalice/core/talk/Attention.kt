package com.dchernykh.healthyalice.core.talk

import java.time.Duration

/** What a phrase heard by a microphone means to the assistant. */
sealed interface Heard {
    /** People talking among themselves. It goes nowhere: not to the model, not to the screen, not to a log. */
    data object NotForMe : Heard

    /** The name alone: the command is coming. */
    data object Called : Heard

    /** Be quiet, now: no model is asked. */
    data object Stop : Heard

    data class Command(
        val text: String,
    ) : Heard
}

/**
 * Decides which of the phrases around the phone are meant for the assistant.
 *
 * Only what follows the name is, or what is said while the assistant waits for an answer: after the bare name, and
 * after a question of its own.
 */
class Attention(
    names: List<String>,
    stopWords: List<String>,
) {
    private val names = names.map(::words).filter { it.isNotEmpty() }
    private val stopWords = stopWords.map(::words).filter { it.isNotEmpty() }

    /** When a phrase that needs no name may begin. */
    private var waiting = LongRange.EMPTY

    /** From now on the next phrase needs no name. */
    fun waitForAnswer(nowMs: Long) {
        waiting = nowMs..nowMs + WINDOW.toMillis()
    }

    /** From now on every phrase needs the name again. */
    fun stopWaiting() {
        waiting = LongRange.EMPTY
    }

    fun isWaiting(nowMs: Long) = nowMs in waiting

    /** Whether a phrase that may still be going on has the name in it. */
    fun isCalledIn(phrase: String) = afterNames(words(phrase)).isNotEmpty()

    /** Whether it ends in an order to be quiet. Obeyed at once: next to music a phrase may take long to end. */
    fun isStop(phrase: String) = command(words(phrase)) in stopWords

    /**
     * A phrase that began in time is an answer, however long it took to say. One that began earlier is not: people
     * were talking, or another microphone has heard the same call.
     */
    fun hear(
        phrase: String,
        nowMs: Long,
        beganMs: Long = nowMs,
    ): Heard {
        val said = words(phrase)
        val isAnswer = isWaiting(beganMs)
        val command = command(said) ?: said.takeIf { isAnswer }
        val isSameCall = command?.isEmpty() == true && isWaiting(nowMs) && !isAnswer
        if (command == null || said.isEmpty() || isSameCall) return Heard.NotForMe
        stopWaiting()
        if (command.isEmpty()) waitForAnswer(nowMs)
        return meaning(command)
    }

    /** What was said into a microphone the owner opened by hand, where the name is not needed. */
    fun hearAddressed(phrase: String): Heard {
        val said = words(phrase)
        return meaning(command(said)?.takeIf { it.isNotEmpty() } ?: said)
    }

    private fun meaning(command: List<String>): Heard =
        when (command) {
            emptyList<String>() -> Heard.Called
            in stopWords -> Heard.Stop
            else -> Heard.Command(command.joinToString(" "))
        }

    /** What follows the first name, for a later one may belong to it. Only an order to be quiet counts after any. */
    private fun command(said: List<String>): List<String>? =
        afterNames(said).let { commands -> commands.firstOrNull { it in stopWords } ?: commands.firstOrNull() }

    private fun afterNames(said: List<String>) = said.indices.mapNotNull { withoutName(said.drop(it)) }

    /** Null when it does not begin with the name. Said twice in a row it is still the name. */
    private fun withoutName(said: List<String>): List<String>? =
        names
            .firstOrNull { said.take(it.size) == it }
            ?.let { said.drop(it.size) }
            ?.let { withoutName(it) ?: it }

    companion object {
        /** How long the next phrase needs no name. */
        val WINDOW: Duration = Duration.ofSeconds(8)

        private val notInWord = Regex("[^\\p{L}\\p{N}]+")

        // U+0451 is written with and without its dots, and a recogniser does not choose as a person does.
        private fun words(text: String) =
            text
                .lowercase()
                .replace('\u0451', '\u0435')
                .split(notInWord)
                .filter { it.isNotEmpty() }
    }
}
