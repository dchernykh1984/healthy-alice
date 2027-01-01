package com.dchernykh.healthyalice.core.memory

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.time.format.DateTimeParseException

/** Keeps [Memory] on disk. [onChange] is called after every change that reached the disk. */
class MemoryFile(
    private val file: File,
    private val onChange: (Memory) -> Unit = {},
) {
    @Volatile
    var memory: Memory = load()
        private set

    /** Throws [IOException] when nothing was written; the memory is then as it was before. */
    @Synchronized
    fun change(edit: (Memory) -> Memory): Memory {
        val changed = edit(memory)
        if (changed == memory) return memory
        // Through a file beside it: a phone that dies half way through a write keeps the old memory whole.
        val draft = File(file.path + ".new")
        draft.outputStream().use {
            it.write(json.encodeToString(changed).toByteArray())
            // Else the new name may reach the disk before what it names, and a flat battery leaves an empty file.
            it.fd.sync()
        }
        Files.move(draft.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        memory = changed
        onChange(changed)
        return changed
    }

    private fun load(): Memory {
        if (!file.exists()) return Memory()
        return try {
            json.decodeFromString<Memory>(file.readText())
        } catch (e: SerializationException) {
            startAfresh(e)
        } catch (e: DateTimeParseException) {
            startAfresh(e)
        }
    }

    /** An unreadable memory is set aside, not written over: it is all the assistant knew. */
    private fun startAfresh(cause: Exception): Memory {
        val aside = File(file.path + ".unreadable")
        if (!file.renameTo(aside)) throw IOException("Cannot set the unreadable memory aside", cause)
        return Memory()
    }

    private companion object {
        // A memory written by a newer version is still read after going back to an older one.
        val json = Json { ignoreUnknownKeys = true }
    }
}
