package com.dchernykh.healthyalice.core.harness

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The services the app knows by name: where each is, and what it has to be told with every question to answer at once
 * and not after a long thought. Which of them is asked, and for which model, the harness says.
 */
enum class ModelService(
    val baseUrl: String,
    val extra: JsonObject,
) {
    DEEPSEEK(
        "https://api.deepseek.com",
        JsonObject(mapOf("thinking" to JsonObject(mapOf("type" to JsonPrimitive("disabled"))))),
    ),

    /** Unless it is told not to think, it refuses a question that comes with tools. */
    OPENAI(
        "https://api.openai.com/v1",
        JsonObject(mapOf("reasoning_effort" to JsonPrimitive("none"))),
    ),

    /** Its newest models cannot be told not to think, only to think little. It also wants to hear where to stop. */
    CLAUDE(
        "https://api.anthropic.com/v1",
        JsonObject(
            mapOf(
                "output_config" to JsonObject(mapOf("effort" to JsonPrimitive("low"))),
                "max_tokens" to JsonPrimitive(16_000),
            ),
        ),
    ),
}
