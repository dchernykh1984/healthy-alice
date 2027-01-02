package com.dchernykh.healthyalice.core.model

import com.dchernykh.healthyalice.core.tools.Tool
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Claude's own protocol. It understands the other one too, but only for trying its models out, and nobody can tell it
 * there how long to think.
 */
internal object ClaudeMessages : Protocol {
    private val THOUGHTS = setOf("thinking", "redacted_thinking")

    override val path = "/messages"

    override fun headers(key: String) = mapOf("x-api-key" to key, "anthropic-version" to "2026-10-21")

    override fun question(
        messages: List<JsonObject>,
        tools: List<Tool>,
    ) = buildJsonObject {
        val (system, said) = messages.partition { it.role == "system" }
        put("system", system.joinToString("\n\n") { it.word("content").orEmpty() })
        put("messages", JsonArray(retold(said)))
        if (tools.isNotEmpty()) put("tools", JsonArray(tools.map(::described)))
    }

    private fun described(tool: Tool) =
        buildJsonObject {
            put("name", tool.name)
            put("description", tool.description)
            put("input_schema", tool.parameters)
        }

    private fun retold(said: List<JsonObject>): List<JsonObject> {
        val question = said.indexOfLast { it.role == "user" }
        val retold = ArrayDeque<JsonObject>()
        said.forEachIndexed { index, message ->
            when {
                message.role == "tool" -> {
                    // All the results that one answer asked for go back to it together.
                    val others = if (said[index - 1].role == "tool") retold.removeLast().blocks else emptyList()
                    retold += message("user", others + result(message))
                }
                message.role == "assistant" && index < question -> {
                    // A thought is sealed together with all that came before it, the system prompt too, and that tells
                    // the time. Under the next question the seal is broken, and the service refuses the whole of it.
                    retold += message("assistant", message.blocks.filter { it.type !in THOUGHTS })
                }
                else -> retold += message
            }
        }
        return retold
    }

    private fun result(message: JsonObject) =
        buildJsonObject {
            put("type", "tool_result")
            put("tool_use_id", message.field("tool_call_id"))
            put("content", message.field("content"))
        }

    override fun read(answer: JsonObject): ModelAnswer {
        val ending = answer.word("stop_reason")
        // What was said before it is not to be used.
        if (ending == "refusal") throw ModelException(ModelTrouble.DECLINED, "The answer ended with $ending")
        val blocks = answer.blocks
        return ModelAnswer(
            message("assistant", blocks),
            blocks.filter { it.type == "text" }.joinToString("") { it.word("text").orEmpty() }.trim(),
            blocks.filter { it.type == "tool_use" }.map { it.toCall(isWhole = ending == "tool_use") },
        )
    }

    /** An answer that ran out of room may have broken off in the middle of a call. */
    private fun JsonObject.toCall(isWhole: Boolean) =
        ToolCall(
            id = field("id").jsonPrimitive.content,
            name = field("name").jsonPrimitive.content,
            arguments = if (isWhole) this["input"] as? JsonObject else null,
        )

    private val JsonObject.role get() = word("role")
    private val JsonObject.type get() = word("type")
    private val JsonObject.blocks get() = field("content").jsonArray.map { it.jsonObject }

    private fun message(
        role: String,
        blocks: List<JsonObject>,
    ) = buildJsonObject {
        put("role", role)
        put("content", JsonArray(blocks))
    }
}
