package com.dchernykh.healthyalice.core.model

import com.dchernykh.healthyalice.core.harness.LanguageModel
import com.dchernykh.healthyalice.core.harness.without
import com.dchernykh.healthyalice.core.net.Http
import com.dchernykh.healthyalice.core.net.HttpAnswer
import com.dchernykh.healthyalice.core.net.HttpRequest
import com.dchernykh.healthyalice.core.tools.Tool
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException

/** One thing the model asks the phone to do. [arguments] is null when the model wrote them down wrong. */
data class ToolCall(
    val id: String,
    val name: String,
    val arguments: JsonObject?,
)

class ModelAnswer(
    /** As the service sent it: some refuse a conversation whose earlier turns come back changed. */
    val message: JsonObject,
    val text: String,
    val calls: List<ToolCall>,
)

/** Why there is no answer, one for each thing the owner can do about it. */
enum class ModelTrouble {
    NOT_CHOSEN,
    NO_KEY,
    KEY_REFUSED,
    LIMIT_REACHED,

    /** No internet, or a service that is down or too busy: from here the two look alike. */
    NO_ANSWER,
    UNEXPECTED_ANSWER,
}

class ModelException(
    val trouble: ModelTrouble,
    /** For the screen, never said aloud. Holds what the service wrote, and never the key. */
    val details: String = "",
    cause: Throwable? = null,
) : Exception("$trouble $details", cause)

/** The language model behind any service that speaks the chat-completions protocol with tools. */
class ChatModel(
    private val settings: LanguageModel,
    private val http: Http,
    private val key: () -> String?,
) {
    fun answer(
        messages: List<JsonObject>,
        tools: List<Tool>,
    ): ModelAnswer {
        val key = usableKey()
        val answer = ask(body(messages, tools).toString(), key)
        val shown = answer.body.without(listOf(key)).take(SHOWN_CHARS)
        troubleOf(answer.status)?.let { throw ModelException(it, "${answer.status} $shown") }
        return try {
            parse(answer.body)
        } catch (e: IllegalArgumentException) {
            // Not JSON, or a field that is missing or of another kind than the protocol says.
            throw ModelException(ModelTrouble.UNEXPECTED_ANSWER, shown, e)
        }
    }

    private fun ask(
        body: String,
        key: String,
    ): HttpAnswer {
        val url = settings.baseUrl.trimEnd('/') + "/chat/completions"
        return try {
            http.ask(HttpRequest(url, mapOf("Authorization" to "Bearer $key"), body))
        } catch (e: IOException) {
            throw ModelException(ModelTrouble.NO_ANSWER, e.message.orEmpty(), e)
        }
    }

    private fun usableKey(): String {
        val key = key()
        val trouble =
            when {
                !settings.isChosen -> ModelTrouble.NOT_CHOSEN
                key.isNullOrEmpty() -> ModelTrouble.NO_KEY
                // A letter of another alphabet that looks the same, or a space in the middle: no service has such keys.
                !key.all { it in '!'..'~' } -> ModelTrouble.KEY_REFUSED
                else -> return key
            }
        throw ModelException(trouble)
    }

    private fun troubleOf(status: Int): ModelTrouble? =
        when (status) {
            in 200..299 -> null
            401, 403 -> ModelTrouble.KEY_REFUSED
            402, 429 -> ModelTrouble.LIMIT_REACHED
            in 500..599 -> ModelTrouble.NO_ANSWER
            else -> ModelTrouble.UNEXPECTED_ANSWER
        }

    private fun body(
        messages: List<JsonObject>,
        tools: List<Tool>,
    ) = buildJsonObject {
        put("model", settings.name)
        put("messages", JsonArray(messages))
        if (tools.isNotEmpty()) put("tools", JsonArray(tools.map(::described)))
        settings.extra.forEach { (name, value) -> put(name, value) }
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

    private fun parse(body: String): ModelAnswer {
        val choices =
            Json
                .parseToJsonElement(body)
                .jsonObject
                .field("choices")
                .jsonArray
        val first = choices.firstOrNull()?.jsonObject ?: throw SerializationException("No choices")
        val ending = (first["finish_reason"] as? JsonPrimitive)?.contentOrNull
        if (ending in BROKEN_OFF) throw ModelException(ModelTrouble.NO_ANSWER, "The answer broke off: $ending")
        val message = first.field("message").jsonObject
        val calls = (message["tool_calls"] as? JsonArray).orEmpty().map { it.jsonObject.toCall() }
        return ModelAnswer(message, (message["content"] as? JsonPrimitive)?.contentOrNull.orEmpty().trim(), calls)
    }

    private fun JsonObject.toCall(): ToolCall {
        val function = field("function").jsonObject
        return ToolCall(
            id = this["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            name = function.field("name").jsonPrimitive.content,
            arguments = function["arguments"]?.asArguments(),
        )
    }

    private fun JsonObject.field(name: String) = this[name] ?: throw SerializationException("No $name")

    /** The protocol says a string that holds JSON; a call without arguments may come as an empty one. */
    private fun JsonElement.asArguments(): JsonObject? {
        val text = jsonPrimitive.content.ifBlank { "{}" }
        return try {
            Json.parseToJsonElement(text) as? JsonObject
        } catch (_: SerializationException) {
            null
        }
    }

    private companion object {
        const val SHOWN_CHARS = 300

        /** How DeepSeek and OpenRouter end an answer that they could not finish. */
        val BROKEN_OFF = listOf("insufficient_system_resource", "aborted", "error")
    }
}

/** The messages a conversation is made of, as the protocol writes them. */
object Messages {
    fun system(text: String) = message("system", text)

    fun user(text: String) = message("user", text)

    fun toolResult(
        call: ToolCall,
        text: String,
    ) = buildJsonObject {
        put("role", "tool")
        put("tool_call_id", call.id)
        put("content", text)
    }

    private fun message(
        role: String,
        text: String,
    ) = buildJsonObject {
        put("role", role)
        put("content", text)
    }
}
