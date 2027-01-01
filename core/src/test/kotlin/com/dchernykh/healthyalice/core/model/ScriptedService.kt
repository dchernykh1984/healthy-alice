package com.dchernykh.healthyalice.core.model

import com.dchernykh.healthyalice.core.net.Http
import com.dchernykh.healthyalice.core.net.HttpAnswer
import com.dchernykh.healthyalice.core.net.HttpRequest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A language model that says what the test wrote for it, in the words of the real protocol. */
class ScriptedService(
    vararg answers: HttpAnswer,
) : Http {
    private val left = ArrayDeque(answers.toList())
    val requests = mutableListOf<HttpRequest>()

    override fun ask(request: HttpRequest): HttpAnswer {
        requests += request
        return left.removeFirst()
    }

    fun sent(index: Int): JsonObject = Json.parseToJsonElement(requests[index].body.orEmpty()).jsonObject

    /** Who says what in a request: "user: hello". */
    fun messages(index: Int): List<String> =
        sent(index).getValue("messages").jsonArray.map { message ->
            val content = message.jsonObject["content"]
            "${message.jsonObject.getValue("role").jsonPrimitive.content}: ${(content as? JsonPrimitive)?.content}"
        }

    companion object {
        fun says(text: String) = HttpAnswer(200, """{"choices":[{"message":{"role":"assistant","content":"$text"}}]}""")

        fun calls(vararg calls: Pair<String, String>): HttpAnswer {
            val written =
                calls.withIndex().map { (index, call) ->
                    val function = """{"name":"${call.first}","arguments":${JsonPrimitive(call.second)}}"""
                    """{"id":"call_$index","type":"function","function":$function}"""
                }
            // "signature" stands for whatever a service adds of its own and wants to see again.
            val message = """"role":"assistant","content":null,"signature":"s-1","tool_calls":$written"""
            return HttpAnswer(200, """{"choices":[{"message":{$message}}]}""")
        }

        fun toolNames(request: JsonObject): List<String> =
            (request["tools"] as? JsonArray).orEmpty().map {
                it.jsonObject
                    .getValue("function")
                    .jsonObject
                    .getValue("name")
                    .jsonPrimitive.content
            }
    }
}
