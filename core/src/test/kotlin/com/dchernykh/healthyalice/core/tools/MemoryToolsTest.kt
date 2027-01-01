package com.dchernykh.healthyalice.core.tools

import com.dchernykh.healthyalice.core.memory.MemoryFile
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MemoryToolsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val memory by lazy { MemoryFile(File(folder.root, "memory.json")) }
    private val clock = Clock.fixed(Instant.parse("2027-01-01T21:40:12Z"), ZoneOffset.UTC)

    private fun arguments(vararg values: Pair<String, Any>) =
        JsonObject(
            values.associate { (name, value) ->
                name to if (value is Number) JsonPrimitive(value) else JsonPrimitive(value.toString())
            },
        )

    private fun remind(vararg values: Pair<String, Any>) = Remind(memory, clock).run(arguments(*values))

    @Test
    fun aNumberIsReadWhetherItCameAsOneOrAsText() {
        Remember(memory).run(arguments("text" to "Lucy is a friend"))
        Remember(memory).run(arguments("text" to "Allergic to nuts"))

        assertEquals("Deleted: Allergic to nuts", Forget(memory).run(arguments("id" to 2)))
        assertEquals("Deleted: Lucy is a friend", Forget(memory).run(arguments("id" to "1")))
        assertContains(Forget(memory).run(arguments("id" to 1)), "no such number")
        assertContains(Forget(memory).run(arguments("id" to "Lucy")), "no such number")
    }

    @Test
    fun aReminderThatCannotRingIsNotSetAndTheReasonIsSaid() {
        assertContains(remind("text" to "Call", "at" to "2026-12-31T09:00", "repeat" to "never"), "already passed")
        assertContains(remind("text" to "Call", "at" to "tomorrow", "repeat" to "never"), "needs a text")
        assertContains(remind("text" to "Call", "at" to "2027-01-02T09:00", "repeat" to "hourly"), "needs a text")
        assertContains(remind("text" to " ", "at" to "2027-01-02T09:00", "repeat" to "never"), "needs a text")
        assertTrue(memory.memory.reminders.isEmpty())
    }

    @Test
    fun aRepeatingReminderSaysWhenItRingsNext() {
        val answer = remind("text" to "Pills", "at" to "2026-12-01T08:30", "repeat" to "Daily")

        assertEquals("Set. It rings next at 2027-01-02T08:30.", answer)
    }

    @Test
    fun everyToolIsNamedAsServicesDemand() {
        for (tool in listOf(Remember(memory), Forget(memory), Remind(memory, clock))) {
            assertTrue(tool.name.matches(Regex("[a-z][a-z0-9_]{0,63}")), tool.name)
        }
    }
}
