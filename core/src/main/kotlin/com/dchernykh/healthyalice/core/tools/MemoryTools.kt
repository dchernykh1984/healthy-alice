package com.dchernykh.healthyalice.core.tools

import com.dchernykh.healthyalice.core.memory.MemoryFile
import com.dchernykh.healthyalice.core.memory.Repeat
import kotlinx.serialization.json.JsonObject
import java.time.Clock
import java.time.LocalDateTime
import java.time.format.DateTimeParseException

/**
 * Where the line between the lasting and the passing is drawn: the model draws it, by [description], and only what
 * it hands to this tool or to [Remind] is ever written to disk.
 */
class Remember(
    private val memory: MemoryFile,
) : Tool {
    override val name = "remember"
    override val description =
        "Keep a fact about the owner for good. Use it when the owner asks to remember something, or mentions what " +
            "will still matter in a month: people and how they are related, dates, tastes, health, home, plans. " +
            "Never for passing things: the weather, a song, a sum, what was asked just now. " +
            "Do not keep what is already kept; forget the old fact first when it has changed."
    override val parameters =
        parameters(Parameter("text", "The fact in one sentence that is clear without this conversation"))

    override fun run(arguments: JsonObject): String {
        val text = arguments.text("text") ?: return "Nothing was kept: the text is missing."
        memory.change { it.remember(text) }
        return "Kept."
    }
}

class Forget(
    private val memory: MemoryFile,
) : Tool {
    override val name = "forget"
    override val description =
        "Delete a kept fact or a reminder, when the owner asks for it or when it is no longer true."
    override val parameters = parameters(Parameter("id", "Its number in the list of what you keep"))

    override fun run(arguments: JsonObject): String {
        val id = arguments.text("id")?.toIntOrNull()
        val text = id?.let(memory.memory::textOf) ?: return "Nothing was deleted: there is no such number."
        memory.change { it.forget(id) }
        return "Deleted: $text"
    }
}

class Remind(
    private val memory: MemoryFile,
    private val clock: Clock,
) : Tool {
    override val name = "remind"
    override val description =
        "Set a reminder; the phone will ring and say it aloud. Birthdays and anniversaries repeat yearly. " +
            "When the owner names a day without an hour, choose 09:00 and say so."
    override val parameters =
        parameters(
            Parameter("text", "What to say when the time comes, clear without this conversation"),
            Parameter("at", "The first time, local, as 2027-09-15T09:00"),
            Parameter("repeat", "How often it comes back", oneOf = Repeat.entries.map { it.name.lowercase() }),
        )

    override fun run(arguments: JsonObject): String {
        val text = arguments.text("text")
        val at = arguments.text("at")?.let(::time)
        val repeat = Repeat.entries.firstOrNull { it.name.equals(arguments.text("repeat"), ignoreCase = true) }
        if (text == null || at == null || repeat == null) {
            return "No reminder was set: it needs a text, a time such as 2027-09-15T09:00 and how often it repeats."
        }
        val now = LocalDateTime.now(clock)
        var next: LocalDateTime? = null
        memory.change { kept ->
            kept.remind(text, at, repeat, now)?.also { next = it.reminders.last().next } ?: kept
        }
        return next?.let { "Set. It rings next at $it." } ?: "No reminder was set: $at has already passed."
    }

    private fun time(text: String): LocalDateTime? =
        try {
            LocalDateTime.parse(text)
        } catch (_: DateTimeParseException) {
            null
        }
}
