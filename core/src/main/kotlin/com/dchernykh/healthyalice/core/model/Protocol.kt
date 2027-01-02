package com.dchernykh.healthyalice.core.model

import com.dchernykh.healthyalice.core.tools.Tool
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** How a service wants to be asked, and how it answers. */
internal interface Protocol {
    /** What comes after the address of the service. */
    val path: String

    fun headers(key: String): Map<String, String>

    /** [messages] are made by [Messages], and those of the model itself are as the service sent them. */
    fun question(
        messages: List<JsonObject>,
        tools: List<Tool>,
    ): JsonObject

    /** Throws [IllegalArgumentException] when a field is missing or of another kind than the protocol says. */
    fun read(answer: JsonObject): ModelAnswer
}

internal fun JsonObject.field(name: String) = this[name] ?: throw SerializationException("No $name")

/** Null when there is no such field, or no single word in it. */
internal fun JsonObject.word(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull
