package com.dchernykh.healthyalice.core.memory

import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MemoryFileTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "memory.json") }

    @Test
    fun whatWasKeptIsThereAfterTheAppStartsAgain() {
        val at = LocalDateTime.parse("2027-09-15T09:00")
        val now = LocalDateTime.parse("2027-01-01T21:40")
        MemoryFile(file).change {
            it.remember("Lucy is a friend").remind("Lucy's birthday", at, Repeat.YEARLY, now) ?: it
        }

        val again = MemoryFile(file).memory
        assertEquals("Lucy is a friend", again.facts.single().text)
        assertEquals(at, again.reminders.single().next)
        assertEquals(3, again.nextId)
    }

    @Test
    fun aMemoryThatCannotBeReadIsSetAsideAndNotWrittenOver() {
        for (broken in listOf(
            "{\"facts\": [",
            """{"reminders":[{"id":1,"text":"t","first":"soon","repeat":"DAILY"}]}""",
        )) {
            file.writeText(broken)

            val memory = MemoryFile(file)
            memory.change { it.remember("Something new") }

            assertEquals(broken, File(file.path + ".unreadable").readText())
            assertEquals(
                "Something new",
                MemoryFile(file)
                    .memory.facts
                    .single()
                    .text,
            )
        }
    }

    @Test
    fun aFieldOfANewerVersionDoesNotCostTheOwnerTheirMemory() {
        file.writeText("""{"facts":[{"id":1,"text":"Lucy is a friend","colour":"blue"}],"nextId":2,"mood":"good"}""")

        assertEquals(
            "Lucy is a friend",
            MemoryFile(file)
                .memory.facts
                .single()
                .text,
        )
    }

    @Test
    fun aChangeThatWasNotWrittenIsNotRememberedEither() {
        val memory = MemoryFile(File(folder.root, "no such folder/memory.json"))

        assertFailsWith<IOException> { memory.change { it.remember("Lucy is a friend") } }
        assertTrue(memory.memory.facts.isEmpty())
    }

    @Test
    fun onlyARealChangeIsAnnounced() {
        val heard = mutableListOf<Int>()
        val memory = MemoryFile(file) { heard += it.facts.size }

        memory.change { it.remember("Lucy is a friend") }
        memory.change { it.forget(99) }

        assertEquals(listOf(1), heard)
        assertFalse(File(file.path + ".new").exists())
    }
}
