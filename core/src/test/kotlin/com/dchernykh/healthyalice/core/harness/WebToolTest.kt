package com.dchernykh.healthyalice.core.harness

import com.dchernykh.healthyalice.core.music.Track
import com.dchernykh.healthyalice.core.music.WrittenMusic
import com.dchernykh.healthyalice.core.net.Http
import com.dchernykh.healthyalice.core.net.HttpAnswer
import com.dchernykh.healthyalice.core.net.HttpRequest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebToolTest {
    private val weather =
        WebToolSettings(
            name = "weather",
            description = "The weather in a city",
            parameters = mapOf("city" to "The city"),
            url = "https://example.com/v1/{city}?units=metric&appid={secret:weather}",
            headers = mapOf("X-Api-Key" to "Key {secret:weather}", "Accept" to "application/json"),
        )

    private val songs =
        WebToolSettings(
            name = "songs",
            description = "Songs by name",
            parameters = mapOf("wish" to "What to look for"),
            url = "https://example.com/search?q={wish}",
            play =
                PlaySettings(
                    list = "response.found",
                    title = "{artist}: {title}",
                    sound = "https://example.com/stream?id={id}&password={secret:music}",
                ),
        )

    private val asked = mutableListOf<HttpRequest>()
    private val music = WrittenMusic()

    private fun run(
        arguments: Map<String, String> = mapOf("city" to "Rio de Janeiro"),
        answer: HttpAnswer = HttpAnswer(200, "{\"t\":31}"),
        secret: String? = "s&1",
        settings: WebToolSettings = weather,
    ) = WebTool(
        settings,
        {
            asked += it
            answer
        },
        music,
    ) { secret }.run(JsonObject(arguments.mapValues { JsonPrimitive(it.value) }))

    private fun play(
        answer: String,
        play: PlaySettings? = songs.play,
    ) = run(mapOf("wish" to "fox"), HttpAnswer(200, answer), settings = songs.copy(play = play))

    @Test
    fun theModelFillsInTheAddressAndThePhoneTheKey() {
        assertEquals("{\"t\":31}", run())

        assertEquals("https://example.com/v1/Rio%20de%20Janeiro?units=metric&appid=s%261", asked.single().url)
        assertEquals(mapOf("X-Api-Key" to "Key s&1", "Accept" to "application/json"), asked.single().headers)
        assertNull(asked.single().body)
    }

    @Test
    fun whatTheModelFillsInCannotLeadElsewhereInTheService() {
        run(mapOf("city" to "x/../admin?all=1#"))

        assertTrue(asked.single().url.startsWith("https://example.com/v1/x%2F..%2Fadmin%3Fall%3D1%23?units"))
    }

    @Test
    fun aKeyTheModelWritesIntoItsWordsIsNotFilledIn() {
        run(mapOf("city" to "{secret:weather}"))

        assertTrue(asked.single().url.startsWith("https://example.com/v1/%7Bsecret%3Aweather%7D?"))
    }

    @Test
    fun whatIsMissingIsSaidAndNothingIsAsked() {
        assertContains(run(arguments = emptyMap()), "[city] is missing")
        assertContains(run(secret = null), "has not typed the key [weather]")
        assertTrue(asked.isEmpty())
    }

    @Test
    fun aRefusalIsNotPassedOffAsTheWeather() {
        assertEquals("Not done: the service answered 404. no such city", run(answer = HttpAnswer(404, "no such city")))
    }

    @Test
    fun anAnswerIsNoLongerThanTheOwnerWantsToPayFor() {
        assertEquals(12_000, run(answer = HttpAnswer(200, "a".repeat(50_000))).length)
    }

    @Test
    fun whatAServiceFoundIsPlayedAndTheModelHearsWhatItIs() {
        val answer =
            """{"response":{"found":[
                {"id":7,"artist":"The Foxes","title":"Snow"},
                {"id":"a b","artist":"Vixen","title":"Den"},
                {"id":9,"title":"Nobody sings it"}
            ]}}"""

        assertEquals("Playing now: The Foxes: Snow. \"next\" goes on with: Vixen: Den", play(answer))

        val expected =
            listOf(
                Track("The Foxes: Snow", "https://example.com/stream?id=7&password=s%261"),
                Track("Vixen: Den", "https://example.com/stream?id=a%20b&password=s%261"),
            )
        assertEquals(expected, music.tracks)
        assertEquals(true, music.continues)
    }

    @Test
    fun aRecordingWithASpaceInItsNameIsFound() {
        play("""[{"title":"My song"}]""", PlaySettings(title = "{title}", sound = "https://example.com/m/{title}.mp3"))

        assertEquals("https://example.com/m/My%20song.mp3", music.tracks.single().url)
    }

    @Test
    fun anAnswerThatIsTheListItselfIsPlayedToo() {
        val stations = PlaySettings(title = "{name}", sound = "{url}", continues = false, live = true)
        val answer =
            """[{"name":"Calm","url":"https://radio.example.com/calm"},{"name":"Old","url":"http://example.com/old"}]"""

        assertContains(play(answer, stations), "Calm")

        val calm = Track("Calm", "https://radio.example.com/calm", isLive = true)
        assertEquals(listOf(calm), music.tracks, "Android refuses http")
        assertEquals(false, music.continues)
    }

    @Test
    fun aServiceCannotTalkTheAppOutOfAKey() {
        val stations = PlaySettings(title = "{name} {name}", sound = "{url}")

        play("""[{"name":"{secret:music}","url":"https://example.com/{secret:music}"}]""", stations)

        val track = Track("{secret:music} {secret:music}", "https://example.com/{secret:music}")
        assertEquals(listOf(track), music.tracks)
    }

    @Test
    fun aKeyTheServiceRepeatsIsNotToldToTheModel() {
        val echo = "No access with s&1 at https://example.com/?appid=s%261"
        val expected = "No access with *** at https://example.com/?appid=***"

        assertEquals(expected, run(answer = HttpAnswer(200, echo)))
        assertEquals("Not done: the service answered 403. $expected", run(answer = HttpAnswer(403, echo)))

        val found = """[{"title":"Snow s&1","url":"https://example.com/7?key=s%261"}]"""
        val withKey =
            songs.copy(url = "${songs.url}&k={secret:music}", play = PlaySettings(title = "{title}", sound = "{url}"))
        assertContains(run(mapOf("wish" to "x"), HttpAnswer(200, found), settings = withKey), "Snow ***")
        assertEquals("https://example.com/7?key=s%261", music.tracks.single().url, "the player needs it")
    }

    @Test
    fun aKeyIsHiddenHoweverTheServiceWritesIt() {
        val key = "a/b+c=\"&\\1"
        val inJson = listOf("a/b+c=\\\"&\\\\1", "a\\/b+c=\\\"&\\\\1", "a\\u002Fb\\u002bc\\u003d\\u0022\\u0026\\u005c1")
        val inAddress = listOf("a%2Fb%2Bc%3D%22%26%5C1", "a%2fb%2bc%3d%22%26%5c1", "a/b%2Bc=%22&%5C1")

        for (written in inJson + inAddress + key) {
            assertEquals("Key *** is refused", "Key $written is refused".without(listOf(key)), written)
        }
        assertEquals("Key a/b is refused", "Key a/b is refused".without(listOf(key)))
    }

    @Test
    fun nothingFoundLeavesTheMusicAsItWas() {
        val before = listOf(Track("Old", "https://example.com/old"))
        music.play(before, continues = true)

        assertContains(play("""{"response":{"found":[]}}"""), "Nothing was found")
        assertContains(play("""{"error":"busy"}"""), "Nothing was found")
        assertContains(play("<html lang=\"en\">Sign in</html>"), "not JSON")

        assertEquals(before, music.tracks)
    }

    @Test
    fun whatIsFoundAfterTheOwnerSaidStopIsNotPlayed() {
        val found = HttpAnswer(200, """{"response":{"found":[{"id":7,"artist":"The Foxes","title":"Snow"}]}}""")
        val service =
            Http {
                Thread.currentThread().interrupt()
                found
            }

        assertFailsWith<InterruptedException> {
            WebTool(songs, service, music) { "s" }.run(JsonObject(mapOf("wish" to JsonPrimitive("fox"))))
        }
        assertTrue(music.tracks.isEmpty())
    }

    @Test
    fun theKeysAToolNeedsAreKnownByName() {
        assertEquals(setOf("weather"), weather.secrets)
        assertEquals(setOf("music"), songs.secrets)
        assertNull(weather.problem())
        assertNull(songs.problem())
    }

    @Test
    fun aKeyIsRefusedWhereverItIsWrittenAndWhatOnlySoundsLikeOneIsNot() {
        val places =
            listOf<(String) -> WebToolSettings>(
                { songs.copy(url = "https://example.com/search?q={wish}&$it") },
                { songs.copy(play = songs.play?.copy(sound = "https://example.com/?id={id}&$it")) },
            )

        for (written in places) {
            for (field in listOf("key=abc", "apikey=abc", "app_id=abc", "auth=abc", "my_token=abc", "key=a{wish}")) {
                assertContains(written(field).problem().orEmpty(), "{secret:NAME}", message = field)
            }
            for (field in listOf("author=andersen", "keywords=cats", "key={wish}", "key={secret:x}")) {
                assertNull(written(field).problem(), field)
            }
        }
    }

    @Test
    fun aToolThatWouldNotWorkOrWouldGiveAKeyAwayIsRefused() {
        fun refusal(broken: WebToolSettings) = assertNotNull(broken.problem(), broken.toString())

        assertContains(refusal(weather.copy(name = "My weather")), "name")
        assertContains(refusal(weather.copy(description = " ")), "description")
        assertContains(refusal(weather.copy(url = "http://example.com/{city}")), "https")
        assertContains(refusal(weather.copy(url = "https://{city}.example.com/")), "host")
        assertContains(refusal(weather.copy(parameters = emptyMap())), "[city]")
        assertContains(refusal(weather.copy(parameters = mapOf("city" to "", "day" to ""))), "day")
        assertContains(refusal(weather.copy(headers = mapOf("Authorization" to "Bearer abc"))), "{secret:NAME}")
        assertContains(refusal(weather.copy(url = "https://example.com/{city}?appid=abc")), "{secret:NAME}")
        assertContains(
            refusal(songs.copy(play = songs.play?.copy(sound = "https://{host}/?password={secret:music}"))),
            "play.sound",
        )
    }
}
