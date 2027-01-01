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
    private val window: Duration = Duration.ofSeconds(8),
) {
    private val names = names.map(::words).filter { it.isNotEmpty() }
    private val stopWords = stopWords.map(::words).filter { it.isNotEmpty() }
    private var waitingUntilMs = Long.MIN_VALUE

    /** From now on the next phrase needs no name. */
    fun waitForAnswer(nowMs: Long) {
        waitingUntilMs = nowMs + window.toMillis()
    }

    fun hear(
        phrase: String,
        nowMs: Long,
    ): Heard {
        val said = words(phrase)
        val waiting = nowMs <= waitingUntilMs
        val afterName = afterName(said)
        val command = afterName ?: said.takeIf { waiting }
        if (command == null || said.isEmpty()) return Heard.NotForMe
        waitingUntilMs = Long.MIN_VALUE
        if (command.isEmpty()) waitForAnswer(nowMs)
        return meaning(command)
    }

    /** What was said into a microphone the owner opened by hand, where the name is not needed. */
    fun hearAddressed(phrase: String): Heard {
        val said = words(phrase)
        return meaning(afterName(said)?.takeIf { it.isNotEmpty() } ?: said)
    }

    private fun meaning(command: List<String>): Heard =
        when (command) {
            emptyList<String>() -> Heard.Called
            in stopWords -> Heard.Stop
            else -> Heard.Command(command.joinToString(" "))
        }

    private fun afterName(said: List<String>): List<String>? =
        said.indices.firstNotNullOfOrNull { start ->
            names
                .firstOrNull { name -> said.subList(start, said.size).take(name.size) == name }
                ?.let { name -> said.drop(start + name.size) }
        }

    private companion object {
        private val notInWord = Regex("[^\\p{L}\\p{N}]+")

        // U+0451 is written with and without its dots, and a recogniser does not choose as a person does.
        fun words(text: String) =
            text
                .lowercase()
                .replace('\u0451', '\u0435')
                .split(notInWord)
                .filter { it.isNotEmpty() }
    }
}
