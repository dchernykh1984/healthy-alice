package com.dchernykh.healthyalice.core.talk

import com.dchernykh.healthyalice.core.memory.Memory
import com.dchernykh.healthyalice.core.memory.Repeat
import com.dchernykh.healthyalice.core.model.ChatModel
import com.dchernykh.healthyalice.core.model.Messages
import com.dchernykh.healthyalice.core.model.ModelAnswer
import com.dchernykh.healthyalice.core.model.ModelException
import com.dchernykh.healthyalice.core.model.ModelTrouble
import com.dchernykh.healthyalice.core.model.ToolCall
import com.dchernykh.healthyalice.core.tools.Tool
import java.io.IOException
import java.time.Clock
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Answers a command: asks the model, does what it wants done, and returns what to say. One command at a time. */
class Assistant(
    private val instructions: String,
    private val model: ChatModel,
    private val tools: List<Tool>,
    private val memory: () -> Memory,
    private val clock: Clock,
    private val conversation: Conversation = Conversation(),
) {
    /**
     * Blocks while the model thinks. Throws [ModelException] when there is no answer, and [InterruptedException]
     * when the thread was interrupted: an owner who said "stop" does not want the music to start after it.
     */
    fun answer(command: String): String {
        val turn = mutableListOf(Messages.user(command))
        val earlier = listOf(Messages.system(situation())) + conversation.recent(clock.millis())
        var wasSilent = false
        repeat(MAX_ROUNDS) {
            stopIfAsked()
            val answer = model.answer(earlier + turn, tools)
            stopIfAsked()
            if (answer.isSilence) {
                // Silence is taken for not being heard. A model lapses into it now and then, but not twice running.
                if (wasSilent) throw ModelException(ModelTrouble.UNEXPECTED_ANSWER, "An empty answer, twice")
                wasSilent = true
                return@repeat
            }
            turn += answer.message
            if (answer.calls.isEmpty()) {
                conversation.add(turn, clock.millis())
                return answer.text
            }
            answer.calls.forEach { call ->
                stopIfAsked()
                turn += Messages.toolResult(call, run(call))
            }
        }
        throw ModelException(ModelTrouble.UNEXPECTED_ANSWER, "No answer after $MAX_ROUNDS rounds of tools")
    }

    /** A picture alone is nothing to say either. */
    private val ModelAnswer.isSilence get() = calls.isEmpty() && text.none(Char::isLetterOrDigit)

    private fun stopIfAsked() {
        if (Thread.interrupted()) throw InterruptedException()
    }

    private fun run(call: ToolCall): String {
        val tool = tools.firstOrNull { it.name == call.name } ?: return "There is no tool named ${call.name}."
        val arguments = call.arguments ?: return "Not done: the arguments are not a JSON object."
        return try {
            tool.run(arguments)
        } catch (e: IOException) {
            // The model has to hear of it, or it tells the owner that all went well.
            "Not done: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    /** What changes least comes first: services charge less for a beginning they have seen before. */
    private fun situation(): String {
        val kept = memory()
        val facts = kept.facts.joinToString("\n") { "${it.id}: ${it.text}" }
        val reminders =
            kept.reminders.joinToString("\n") {
                val repeat = if (it.repeat == Repeat.NEVER) "once" else it.repeat.name.lowercase()
                "${it.id}: ${it.next}, $repeat: ${it.text}"
            }
        val now = ZonedDateTime.now(clock).truncatedTo(ChronoUnit.MINUTES)
        return listOf(
            instructions,
            "What you keep about the owner, by number:\n${facts.ifEmpty { NOTHING }}",
            "Reminders that are set, by number:\n${reminders.ifEmpty { NOTHING }}",
            "Now it is ${now.format(nowFormat)}, time zone ${now.zone}.",
        ).joinToString("\n\n")
    }

    private companion object {
        /** A command that needs more than this is a model going round in circles on the owner's money. */
        const val MAX_ROUNDS = 6
        const val NOTHING = "nothing yet"
        val nowFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, yyyy-MM-dd'T'HH:mm", Locale.ENGLISH)
    }
}

// shortcut: everything kept goes with every question; look facts up by meaning once an owner has hundreds.
