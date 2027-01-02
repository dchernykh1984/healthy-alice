package com.dchernykh.healthyalice.core.harness

import com.dchernykh.healthyalice.core.music.Track
import com.dchernykh.healthyalice.core.tools.text
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Turns the answer of a [WebToolSettings] into something to listen to: where in its JSON the recordings are.
 * `{field}` stands for a field of one of them.
 */
@Serializable
data class PlaySettings(
    /** The way to their list, such as `response.songs`. Empty when the answer is the list itself. */
    val list: String = "",
    val title: String,
    /** The address of the sound. */
    val sound: String,
    /** Whether the next recording begins by itself when one ends. */
    val continues: Boolean = true,
    /** Whether they are radio stations, which never end: one that breaks off is opened again. */
    val live: Boolean = false,
) {
    /** Throws [kotlinx.serialization.SerializationException] when the answer is not JSON. */
    internal fun tracks(
        answer: String,
        secret: (String) -> String,
    ): List<Track> {
        val found = Json.parseToJsonElement(answer).at(list)
        return (found as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { recording ->
            val title = filled(title, recording, secret)
            val sound = filled(sound, recording, secret)
            // Android plays nothing from an address anyone on the way could change.
            if (title != null && sound?.startsWith("https://") == true) Track(title, sound, live) else null
        }
    }

    /** Null when the recording lacks a field. In one pass: a title that reads `{secret:x}` must not become the key. */
    private fun filled(
        template: String,
        recording: JsonObject,
        secret: (String) -> String,
    ): String? {
        val alone = field.matchEntire(template)
        if (alone != null) return recording.field(alone.groupValues[2])
        var lacks = false
        val text =
            field.replace(template) { match ->
                val (isSecret, name) = match.destructured
                val value = if (isSecret.isEmpty()) recording.field(name) else secret(name)
                if (value == null) lacks = true
                if (template.startsWith("https://")) encoded(value.orEmpty()) else value.orEmpty()
            }
        return text.takeUnless { lacks }
    }

    internal fun problem(): String? =
        list.strange("play.list")
            ?: title.strange("play.title", ownField)
            ?: sound.strange("play.sound", ownField, WebToolSettings.secret)
            ?: "\"play.sound\" is a field in braces, such as {audio}, or an address that starts with https://"
                .takeUnless { sound.startsWith("{") || sound.startsWith("https://") }

    /** What [way] leads to: a dot goes from an object to what lies in it. */
    private fun JsonElement.at(way: String): JsonElement? =
        way.split('.').filter { it.isNotEmpty() }.fold<String, JsonElement?>(this) { at, name ->
            (at as? JsonObject)?.get(name)
        }

    private fun JsonObject.field(way: String): String? =
        (at(way.substringBeforeLast('.', "")) as? JsonObject)?.text(way.substringAfterLast('.'))

    private companion object {
        val field = Regex("\\{(secret:)?($NAME)\\}")
        val ownField = Regex("\\{(?!(?i:secret)\\s*:)$NAME\\}")
    }
}
