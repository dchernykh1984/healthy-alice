package com.dchernykh.healthyalice.core.memory

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Something worth knowing next month: who Lucy is, what the owner is allergic to. */
@Serializable
data class Fact(
    val id: Int,
    val text: String,
)

@Serializable
enum class Repeat(
    internal val unit: ChronoUnit?,
) {
    NEVER(null),
    DAILY(ChronoUnit.DAYS),
    WEEKLY(ChronoUnit.WEEKS),
    MONTHLY(ChronoUnit.MONTHS),
    YEARLY(ChronoUnit.YEARS),
}

/**
 * Times are the clock on the wall, without a zone: nine in the morning stays nine in the morning for an owner
 * who has flown somewhere.
 */
@Serializable
data class Reminder(
    val id: Int,
    val text: String,
    /** The first time, from which every repetition is counted: 29 February comes back in a leap year. */
    @Serializable(LocalDateTimeAsText::class) val first: LocalDateTime,
    val repeat: Repeat,
    /** When it rings next. One that is past was missed while the phone was off, and rings at once. */
    @Serializable(LocalDateTimeAsText::class) val next: LocalDateTime = first,
) {
    /** The same reminder waiting for its next time after [now], or null when there is none. */
    fun after(now: LocalDateTime): Reminder? {
        val unit = repeat.unit ?: return takeIf { first > now }
        val passed = unit.between(first, now).coerceAtLeast(0)
        val upcoming = generateSequence(passed) { it + 1 }.map { first.plus(it, unit) }.first { it > now }
        return copy(next = upcoming)
    }
}

/** All the assistant keeps for good. A passing question never gets here. */
@Serializable
data class Memory(
    val facts: List<Fact> = emptyList(),
    val reminders: List<Reminder> = emptyList(),
    /** Facts and reminders share one row of numbers, which is never used twice, so "forget 4" means one thing. */
    val nextId: Int = 1,
) {
    fun remember(text: String) = copy(facts = facts + Fact(nextId, text), nextId = nextId + 1)

    /** Null when the moment has passed and will not come again. */
    fun remind(
        text: String,
        at: LocalDateTime,
        repeat: Repeat,
        now: LocalDateTime,
    ): Memory? =
        Reminder(nextId, text, at, repeat).after(now)?.let {
            copy(reminders = reminders + it, nextId = nextId + 1)
        }

    fun forget(id: Int) = copy(facts = facts.filter { it.id != id }, reminders = reminders.filter { it.id != id })

    fun textOf(id: Int): String? =
        facts.firstOrNull { it.id == id }?.text ?: reminders.firstOrNull { it.id == id }?.text

    fun due(now: LocalDateTime): List<Reminder> = reminders.filter { it.next <= now }.sortedBy { it.next }

    /** What is left once [rung] have rung: the repeating ones wait for their next time, the others are done with. */
    fun afterRinging(
        rung: List<Reminder>,
        now: LocalDateTime,
    ): Memory {
        val ids = rung.map { it.id }.toSet()
        return copy(reminders = reminders.mapNotNull { if (it.id in ids) it.after(now) else it })
    }
}

internal object LocalDateTimeAsText : KSerializer<LocalDateTime> {
    override val descriptor = PrimitiveSerialDescriptor("LocalDateTime", PrimitiveKind.STRING)

    override fun serialize(
        encoder: Encoder,
        value: LocalDateTime,
    ) = encoder.encodeString(value.toString())

    override fun deserialize(decoder: Decoder): LocalDateTime = LocalDateTime.parse(decoder.decodeString())
}
