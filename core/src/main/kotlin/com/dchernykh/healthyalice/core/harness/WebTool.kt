package com.dchernykh.healthyalice.core.harness

import com.dchernykh.healthyalice.core.music.Music
import com.dchernykh.healthyalice.core.net.Http
import com.dchernykh.healthyalice.core.net.HttpRequest
import com.dchernykh.healthyalice.core.tools.Parameter
import com.dchernykh.healthyalice.core.tools.Tool
import com.dchernykh.healthyalice.core.tools.parameters
import com.dchernykh.healthyalice.core.tools.text
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import java.io.IOException
import java.net.URLEncoder

/**
 * A tool the owner describes in `harness/tools/<name>.json`, without code: an address to read and what to put
 * into it. `{place}` stands for what the model fills in, `{secret:NAME}` for a key typed into the app.
 */
@Serializable
data class WebToolSettings(
    val name: String,
    val description: String,
    /** What the model fills in: a name and what it means. */
    val parameters: Map<String, String> = emptyMap(),
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    /** The answer is not read but played. */
    val play: PlaySettings? = null,
) {
    /** The keys this tool needs, which the app then asks the owner for. */
    val secrets: Set<String>
        get() =
            (headers.values + url + play?.sound.orEmpty())
                .flatMap { text -> secret.findAll(text).map { it.groupValues[1] } }
                .toSet()

    internal fun problem(): String? {
        val used = place.findAll(url).map { it.groupValues[1] }.toSet()
        val strange = strange()
        return when {
            !name.matches(toolName) -> "\"name\" is small Latin letters, digits and underscores, at most 64"
            description.isBlank() -> "\"description\" is all the model knows about the tool"
            !url.startsWith("https://") -> "\"url\" has to start with https://"
            !namesItsHost(url) -> "the host in \"url\" is fixed: the model must not choose where a key is sent"
            play != null && play.sound.contains(secret) && !namesItsHost(play.sound) ->
                "the host in \"play.sound\" is fixed when a key is sent there"
            strange != null -> strange
            !headers.all { canBeSent(it.key, it.value) } ->
                "\"headers\" are Latin letters, digits and signs: nothing else can be sent in them"
            used != parameters.keys -> "\"url\" uses $used and \"parameters\" describes ${parameters.keys}"
            holdsKey() -> "write {secret:NAME} instead of the key itself: everything here is packed into the app"
            else -> null
        }
    }

    private fun strange(): String? =
        url.strange("url", place, secret)
            ?: headers.values.firstNotNullOfOrNull { it.strange("headers", secret) }
            ?: play?.problem()

    private fun canBeSent(
        header: String,
        value: String,
    ) = header.matches(headerName) && value.replace(secret, "").all { it in ' '..'~' }

    private fun namesItsHost(address: String) =
        address.startsWith("https://") &&
            '{' !in address.removePrefix("https://").substringBefore('/').substringBefore('?')

    private fun holdsKey(): Boolean {
        val inHeader = headers.any { (name, value) -> name.contains(keyLike) && !value.contains(secret) }
        val fields = listOf(url, play?.sound.orEmpty()).flatMap { it.substringAfter('?', "").split('&') }
        return inHeader ||
            fields.any {
                val value = it.substringAfter('=', "")
                // What is filled in later, and nothing else, is no key.
                it.substringBefore('=').contains(keyLike) && !value.contains(secret) && !value.matches(filledIn)
            }
    }

    internal companion object {
        val place = Regex("\\{([a-z][a-z0-9_]*)\\}")
        val secret = Regex("\\{secret:($NAME)\\}")
        private val filledIn = Regex("\\{[^{}]+\\}")
        private val toolName = Regex("[a-z][a-z0-9_]{0,63}")
        private val headerName = Regex("[!#$%&'*+.^_`|~0-9A-Za-z-]+")
    }
}

/** The name of a field or of a key. A space at either end of it is only ever a slip. */
internal const val NAME = "[^{}\"\\s](?:[^{}\"]*[^{}\"\\s])?"

private val braces = Regex("\\{[^{}\"]*\\}")
private val brace = Regex("\\{[^{}]*\\}?|\\}")

/** Names what has a brace at [place] and is none of the [known] forms: it would be sent, or told, as it stands. */
internal fun String.strange(
    place: String,
    vararg known: Regex,
): String? {
    val rest = replace(known.joinToString("|") { it.pattern }.toRegex(), "")
    // JSON, which has quotes, is meant to be sent as it stands.
    val isJson = '"' in rest && rest.count { it == '{' } == rest.count { it == '}' }
    return (if (isJson) braces else brace).find(rest)?.let {
        "\"$place\" holds ${it.value}, which nothing fills in there: harness/README.md says what may stand in braces"
    }
}

class WebTool(
    private val settings: WebToolSettings,
    private val http: Http,
    private val music: Music,
    private val secret: (String) -> String?,
) : Tool {
    override val name = settings.name
    override val description = settings.description
    override val parameters: JsonObject =
        parameters(settings.parameters.map { (name, meaning) -> Parameter(name, meaning) })

    override fun run(arguments: JsonObject): String {
        val missing = settings.parameters.keys.filter { arguments.text(it) == null }
        if (missing.isNotEmpty()) return "Not done: $missing is missing."
        val keys = settings.secrets.associateWith { secret(it).orEmpty() }
        val absent = keys.filterValues { it.isEmpty() }.keys
        if (absent.isNotEmpty()) return "Not done: the owner has not typed the key $absent into the app's settings yet."

        val url =
            WebToolSettings.place
                .replace(settings.url) { encoded(arguments.text(it.groupValues[1]).orEmpty()) }
                .withSecrets { encoded(keys.getValue(it)) }
        val headers = settings.headers.mapValues { (_, value) -> value.withSecrets(keys::getValue) }
        val answer =
            try {
                http.ask(HttpRequest(url, headers))
            } catch (e: IOException) {
                // The model is told of it, and Android's client quotes an address it refuses, with the key in it.
                throw IOException("$e".without(keys.values), e)
            }
        val body = answer.body.without(keys.values).take(MAX_CHARS)
        return when {
            !answer.isSuccess -> "Not done: the service answered ${answer.status}. $body"
            settings.play == null -> body
            else -> play(settings.play, answer.body, keys::getValue).without(keys.values)
        }
    }

    private fun play(
        settings: PlaySettings,
        answer: String,
        secret: (String) -> String,
    ): String {
        val tracks =
            try {
                settings.tracks(answer, secret)
            } catch (_: SerializationException) {
                return "Not done: the service's answer is not JSON."
            }
        if (tracks.isEmpty()) return "Nothing was found, so nothing is playing."
        // The network takes its time, and "stop" said meanwhile is not to be followed by music.
        if (Thread.interrupted()) throw InterruptedException()
        music.play(tracks, settings.continues)
        val others = tracks.drop(1).joinToString("; ") { it.title }
        return "Playing now: ${tracks.first().title}. \"next\" goes on with: ${others.ifEmpty { "nothing" }}"
    }

    private fun String.withSecrets(value: (String) -> String) =
        WebToolSettings.secret.replace(this) { value(it.groupValues[1]) }

    private companion object {
        /** The model reads every character of the answer, and the owner pays for it. */
        const val MAX_CHARS = 12_000
    }
}

// A form writes a space as "+", which in a path is a plus.
internal fun encoded(text: String) = URLEncoder.encode(text, Charsets.UTF_8.name()).replace("+", "%20")

/**
 * A service may repeat a key it was asked with, and the key is nobody else's business: not the language model's, and
 * not that of whoever looks over the owner's shoulder.
 */
internal fun String.without(keys: Collection<String>) =
    keys.fold(this) { text, key -> text.replace(Regex(key.map(::inAnyForm).joinToString("")), "***") }

/** As it is, as JSON writes it, with a backslash or as a number, and as an address does. */
private fun inAnyForm(letter: Char): String {
    val numbers = listOf("\\u%04x".format(letter.code), encoded("$letter")).joinToString("|", transform = Regex::escape)
    return "(?:\\\\?${Regex.escape("$letter")}|(?i:$numbers))"
}
