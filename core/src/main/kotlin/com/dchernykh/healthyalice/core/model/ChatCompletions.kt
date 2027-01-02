package com.dchernykh.healthyalice.core.model

import com.dchernykh.healthyalice.core.tools.Tool
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** The protocol that OpenAI began and nearly every service speaks. */
internal object ChatCompletions : Protocol {
    /** How DeepSeek and OpenRouter end an answer that they could not finish. */
    private val BROKEN_OFF = listOf("insufficient_system_resource", "aborted", "error")

    override val path = "/chat/completions"

    override fun headers(key: String) = mapOf("Authorization" to "Bearer $key")

    override fun question(
        messages: List<JsonObject>,
        tools: List<Tool>,
    ) = buildJsonObject {
        put("messages", JsonArray(messages))
        if (tools.isNotEmpty()) put("tools", JsonArray(tools.map(::described)))
    }

    private fun described(tool: Tool) =
        buildJsonObject {
            put("type", "function")
            put(
                "function",
                buildJsonObject {
                    put("name", tool.name)
                    put("description", tool.description)
                    put("parameters", tool.parameters)
                },
            )
        }

    override fun read(answer: JsonObject): ModelAnswer {
        val choices = answer.field("choices").jsonArray
        val first = choices.firstOrNull()?.jsonObject ?: throw SerializationException("No choices")
        val ending = first.word("finish_reason")
        if (ending in BROKEN_OFF) throw ModelException(ModelTrouble.NO_ANSWER, "The answer broke off: $ending")
        if (ending == "content_filter") throw ModelException(ModelTrouble.DECLINED, "The answer ended with $ending")
        val message = first.field("message").jsonObject
        val calls = (message["tool_calls"] as? JsonArray).orEmpty().map { it.jsonObject.toCall() }
        return ModelAnswer(message, message.word("content").orEmpty().trim(), calls)
    }

    private fun JsonObject.toCall(): ToolCall {
        val function = field("function").jsonObject
        return ToolCall(
            id = word("id").orEmpty(),
            name = function.field("name").jsonPrimitive.content,
            arguments = function["arguments"]?.asArguments(),
        )
    }

    /** The protocol says a string that holds JSON; a call without arguments may come as an empty one. */
    private fun JsonElement.asArguments(): JsonObject? {
        val text = jsonPrimitive.content.ifBlank { "{}" }
        return try {
            Json.parseToJsonElement(text) as? JsonObject
        } catch (_: SerializationException) {
            null
        }
    }
}
