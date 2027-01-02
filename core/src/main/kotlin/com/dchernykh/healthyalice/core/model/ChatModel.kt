package com.dchernykh.healthyalice.core.model

import com.dchernykh.healthyalice.core.harness.LanguageModel
import com.dchernykh.healthyalice.core.harness.ModelService
import com.dchernykh.healthyalice.core.harness.without
import com.dchernykh.healthyalice.core.net.Http
import com.dchernykh.healthyalice.core.net.HttpAnswer
import com.dchernykh.healthyalice.core.net.HttpRequest
import com.dchernykh.healthyalice.core.tools.Tool
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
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

    /** It knows no model of that name, or does not serve this country. The details say what it does not like. */
    QUESTION_REFUSED,

    /** The model took the question and will not answer it, whether by its own rules or by its maker's. */
    DECLINED,
    UNEXPECTED_ANSWER,
}

class ModelException(
    val trouble: ModelTrouble,
    /** For the screen, never said aloud. Holds what the service wrote, and never the key. */
    val details: String = "",
    cause: Throwable? = null,
) : Exception("$trouble $details", cause)

/** The language model that the harness names, whatever protocol its service speaks. */
class ChatModel(
    private val settings: LanguageModel,
    private val http: Http,
    private val key: () -> String?,
) {
    private val protocol = if (settings.knownService == ModelService.CLAUDE) ClaudeMessages else ChatCompletions

    fun answer(
        messages: List<JsonObject>,
        tools: List<Tool>,
    ): ModelAnswer {
        val key = usableKey()
        val answer = ask(body(messages, tools).toString(), key)
        val shown = answer.body.without(listOf(key)).take(SHOWN_CHARS)
        troubleOf(answer.status)?.let { throw ModelException(it, "${answer.status} $shown") }
        return try {
            protocol.read(Json.parseToJsonElement(answer.body).jsonObject)
        } catch (e: IllegalArgumentException) {
            // Not JSON, or a field that is missing or of another kind than the protocol says.
            throw ModelException(ModelTrouble.UNEXPECTED_ANSWER, shown, e)
        }
    }

    private fun ask(
        body: String,
        key: String,
    ): HttpAnswer =
        try {
            http.ask(HttpRequest(settings.address + protocol.path, protocol.headers(key), body))
        } catch (e: IOException) {
            throw ModelException(ModelTrouble.NO_ANSWER, e.message.orEmpty(), e)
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
            401 -> ModelTrouble.KEY_REFUSED
            402, 429 -> ModelTrouble.LIMIT_REACHED
            in 400..499 -> ModelTrouble.QUESTION_REFUSED
            in 500..599 -> ModelTrouble.NO_ANSWER
            else -> ModelTrouble.UNEXPECTED_ANSWER
        }

    private fun body(
        messages: List<JsonObject>,
        tools: List<Tool>,
    ) = JsonObject(
        mapOf("model" to JsonPrimitive(settings.name)) + protocol.question(messages, tools) + settings.parameters,
    )

    private companion object {
        const val SHOWN_CHARS = 300
    }
}

/** The messages a conversation is made of besides the model's own, as [ChatCompletions] writes them. */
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
