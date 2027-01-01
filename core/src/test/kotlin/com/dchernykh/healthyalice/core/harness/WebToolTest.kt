package com.dchernykh.healthyalice.core.harness

import com.dchernykh.healthyalice.core.net.HttpAnswer
import com.dchernykh.healthyalice.core.net.HttpRequest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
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

    private val asked = mutableListOf<HttpRequest>()

    private fun run(
        arguments: Map<String, String> = mapOf("city" to "Rio de Janeiro"),
        answer: HttpAnswer = HttpAnswer(200, "{\"t\":31}"),
        secret: String? = "s&1",
    ) = WebTool(
        weather,
        {
            asked += it
            answer
        },
    ) { secret }.run(JsonObject(arguments.mapValues { JsonPrimitive(it.value) }))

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
    fun theKeysAToolNeedsAreKnownByName() {
        assertEquals(setOf("weather"), weather.secrets)
        assertNull(weather.problem())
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
    }
}
