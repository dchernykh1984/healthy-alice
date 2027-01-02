package com.dchernykh.healthyalice.core.harness

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.Locale

/** What the owner wrote in `harness/harness.json`. */
@Serializable
data class HarnessSettings(
    /** What the assistant answers to, as it is said aloud. */
    val name: String,
    /** Other ways the recogniser may write the name down. */
    val alsoHeardAs: List<String> = emptyList(),
    /** BCP 47. Chooses the voice. */
    val language: String,
    /** Said after the name, each of these silences the assistant at once, without asking the model. */
    val stopWords: List<String>,
    val speech: SpeechModel,
    val model: LanguageModel,
)

/** The neural network that recognises speech on the phone: a Vosk model, as its site offers it. */
@Serializable
data class SpeechModel(
    val url: String,
    val sha256: String,
)

/** The language model that is asked what to do, and the service that runs it. */
@Serializable
data class LanguageModel(
    /** One of [ModelService], in letters of any size. Any other service is named by [baseUrl]. */
    val service: String = "",
    val name: String = "",
    /** Up to and not including `/chat/completions`. Goes before the address that [service] has of its own. */
    val baseUrl: String = "",
    /** Sent with every request. A field goes before the same one of [ModelService.extra]; null takes that out. */
    val extra: JsonObject = JsonObject(emptyMap()),
) {
    val knownService get() = ModelService.entries.firstOrNull { it.name.equals(service, ignoreCase = true) }
    val address get() = baseUrl.ifBlank { knownService?.baseUrl.orEmpty() }.trimEnd('/')
    val parameters get() = (knownService?.extra.orEmpty() + extra).filterValues { it !is JsonNull }
    val isChosen get() = address.isNotEmpty() && name.isNotBlank()

    /** Where a key to this model opens the door. */
    val host get() = address.substringAfter("://").substringBefore('/')
}

/** Where the harness is read from: a folder in the tests, the app's assets on the phone. */
interface HarnessFiles {
    fun read(path: String): String

    /** The names of the files in a folder; none when there is no such folder. */
    fun list(folder: String): List<String>
}

/** Says what is wrong in words the owner of a copy can act on: it is what a failed build shows them. */
class HarnessException(
    message: String,
) : Exception(message)

/** What makes one assistant differ from another. */
class Harness(
    val settings: HarnessSettings,
    /** Every file of `harness/instructions/`, in the order of their names. */
    val instructions: String,
    /** Every file of `harness/tools/`. */
    val tools: List<WebToolSettings> = emptyList(),
) {
    /** The names of the keys the owner's tools need. The app asks for them; the harness only names them. */
    val secrets: Set<String> get() = tools.flatMap { it.secrets }.toSortedSet()

    companion object {
        private const val SETTINGS = "harness.json"
        private const val INSTRUCTIONS = "instructions"
        private const val TOOLS = "tools"
        private val OWN_TOOLS = listOf("remember", "forget", "remind", "control_music")

        // An unknown field is refused, not skipped: it is a misspelt setting, or a key somebody put where
        // everyone who gets hold of the app file can read it.
        private val json = Json

        fun load(files: HarnessFiles): Harness {
            val settings = files.parse<HarnessSettings>(SETTINGS) { it.problem() }
            val instructions =
                files
                    .list(INSTRUCTIONS)
                    .filter { it.endsWith(".md") }
                    .sorted()
                    .joinToString("\n\n") { files.read("$INSTRUCTIONS/$it").trim() }
            val tools =
                files
                    .list(TOOLS)
                    .filter { it.endsWith(".json") }
                    .sorted()
                    .map { file -> files.parse<WebToolSettings>("$TOOLS/$file") { it.problem() } }
            val twice = (tools.map { it.name } + OWN_TOOLS).groupBy { it }.filterValues { it.size > 1 }.keys
            if (twice.isNotEmpty()) {
                throw HarnessException("harness/$TOOLS: two tools are named $twice; the app itself brings $OWN_TOOLS")
            }
            return Harness(settings, instructions, tools)
        }

        private inline fun <reified T> HarnessFiles.parse(
            path: String,
            problem: (T) -> String?,
        ): T {
            val parsed =
                try {
                    json.decodeFromString<T>(read(path))
                } catch (expected: SerializationException) {
                    // Its first line only: the next ones quote the file, and with it a key somebody put there.
                    throw HarnessException("harness/$path: ${expected.message?.lineSequence()?.first()}")
                }
            problem(parsed)?.let { throw HarnessException("harness/$path: $it") }
            return parsed
        }
    }
}

private val sha256 = Regex("[0-9a-f]{64}")

private fun HarnessSettings.problem(): String? =
    when {
        (alsoHeardAs + name).any { spoken -> spoken.none(Char::isLetter) } ->
            "\"name\" and \"alsoHeardAs\" are said aloud, so each needs letters"
        Locale.forLanguageTag(language).language.isEmpty() ->
            "\"language\" is a tag such as \"ru-RU\" or \"en-US\", not \"$language\""
        stopWords.none { it.isNotBlank() } ->
            "\"stopWords\" needs a word that silences the assistant"
        !speech.url.startsWith("https://") || !speech.sha256.matches(sha256) ->
            "\"speech\" needs an https address and the file's SHA-256, 64 small letters and digits"
        model.service.isNotEmpty() && model.knownService == null ->
            "\"model.service\" is one of ${ModelService.entries.map { it.name.lowercase() }}; " +
                "leave it out for any other, and give its address in \"model.baseUrl\""
        model.address.isEmpty() != model.name.isBlank() ->
            "\"model\" needs two things: a \"name\", and the \"service\" or the \"baseUrl\" to ask for it"
        model.baseUrl.isNotBlank() && !model.baseUrl.startsWith("https://") ->
            "\"model.baseUrl\" has to start with https://, for the key travels with every request"
        model.extra.keyField() != null ->
            "\"model.extra\" holds [${model.extra.keyField()}]: a key is typed into the app, where nobody else sees it"
        else -> null
    }

/** What a field that holds a key is called. An author and a keyword are not keys. */
internal val keyLike =
    Regex("auth(?!or(?!i))|key(?!_?word)|token|secret|passw|app[-_]?id(?!s)", RegexOption.IGNORE_CASE)

/** The name of the first field, at any depth, that looks like it holds a key. A number under it is only a limit. */
private fun JsonElement.keyField(): String? =
    when (this) {
        is JsonArray -> firstNotNullOfOrNull { it.keyField() }
        is JsonObject ->
            entries.firstNotNullOfOrNull { (name, value) ->
                // A name OpenAI gives to conversations that begin alike; it opens nothing.
                val isHarmless = name == "prompt_cache_key" || (value as? JsonPrimitive)?.isString != true
                if (!isHarmless && name.contains(keyLike)) name else value.keyField()
            }
        else -> null
    }
