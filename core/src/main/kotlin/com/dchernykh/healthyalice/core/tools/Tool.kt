package com.dchernykh.healthyalice.core.tools

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * Something the phone can do when the model asks for it.
 *
 * This is where the owner of a copy adds what JSON in `harness/tools/` cannot say: write a class, add it to the
 * list in the phone app, and the model learns of it from [description].
 */
interface Tool {
    /** Small letters, digits and underscores. */
    val name: String

    /** What it does and when to use it. The model knows nothing else about the tool. */
    val description: String

    /** A JSON schema; [parameters] writes the usual kind. */
    val parameters: JsonObject

    /**
     * Does it, and says in a few words what came of it: the model reads them and tells the owner. A request that
     * cannot be met is such an answer too, with the reason.
     */
    fun run(arguments: JsonObject): String
}

class Parameter(
    val name: String,
    val description: String,
    val required: Boolean = true,
    val oneOf: List<String> = emptyList(),
)

fun parameters(vararg parameters: Parameter): JsonObject = parameters(parameters.asList())

fun parameters(parameters: List<Parameter>): JsonObject =
    buildJsonObject {
        put("type", "object")
        put(
            "properties",
            JsonObject(
                parameters.associate { parameter ->
                    parameter.name to
                        buildJsonObject {
                            put("type", "string")
                            put("description", parameter.description)
                            if (parameter.oneOf.isNotEmpty()) {
                                put("enum", JsonArray(parameter.oneOf.map(::JsonPrimitive)))
                            }
                        }
                },
            ),
        )
        put("required", JsonArray(parameters.filter { it.required }.map { JsonPrimitive(it.name) }))
    }

/** A model that was asked for a string sends a number as often as not; both are read. */
fun JsonObject.text(name: String): String? =
    (this[name] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
