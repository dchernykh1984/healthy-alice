package com.dchernykh.healthyalice.core.model

import com.dchernykh.healthyalice.core.harness.LanguageModel
import com.dchernykh.healthyalice.core.model.ScriptedService.Companion.calls
import com.dchernykh.healthyalice.core.model.ScriptedService.Companion.says
import com.dchernykh.healthyalice.core.net.HttpAnswer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

class ChatModelTest {
    private val settings =
        LanguageModel(
            baseUrl = "https://example.com/v1/",
            name = "some-model",
            extra = JsonObject(mapOf("reasoning_effort" to JsonPrimitive("none"))),
        )

    private fun trouble(
        answer: HttpAnswer,
        settings: LanguageModel = this.settings,
        key: String? = "k-secret",
    ) = assertFailsWith<ModelException> {
        ChatModel(settings, ScriptedService(answer)) { key }.answer(listOf(Messages.user("hi")), emptyList())
    }

    @Test
    fun aQuestionGoesWhereTheHarnessSaysWithTheKeyFromThePhone() {
        val service = ScriptedService(says("Hello"))

        val answer = ChatModel(settings, service) { "k-secret" }.answer(listOf(Messages.user("hi")), emptyList())

        assertEquals("Hello", answer.text)
        assertEquals("https://example.com/v1/chat/completions", service.requests.single().url)
        assertEquals("Bearer k-secret", service.requests.single().headers["Authorization"])
        assertEquals(JsonPrimitive("some-model"), service.sent(0)["model"])
        assertEquals(JsonPrimitive("none"), service.sent(0)["reasoning_effort"], "what the service wants besides")
        assertNull(service.sent(0)["tools"], "some services refuse an empty list of tools")
    }

    @Test
    fun whatTheModelWantsDoneIsReadWithItsArguments() {
        val service =
            ScriptedService(
                calls(
                    "remember" to """{"text":"Lucy is a friend"}""",
                    "stop" to "",
                    "play" to "{oops",
                ),
            )

        val calls = ChatModel(settings, service) { "k" }.answer(emptyList(), emptyList()).calls

        assertEquals(listOf("remember", "stop", "play"), calls.map { it.name })
        assertEquals(JsonPrimitive("Lucy is a friend"), calls[0].arguments?.get("text"))
        assertEquals(JsonObject(emptyMap()), calls[1].arguments, "no arguments at all is a whole request")
        assertNull(calls[2].arguments, "and broken ones are told apart from none")
    }

    @Test
    fun theEmptyLinesOfAServiceUnderLoadAreNoPartOfItsAnswer() {
        val late = says("Hello").let { it.copy(body = "\n\n\n" + it.body) }

        assertEquals("Hello", ChatModel(settings, ScriptedService(late)) { "k" }.answer(emptyList(), emptyList()).text)
    }

    @Test
    fun eachTroubleIsToldApartForTheOwnerCanDoSomethingAboutEach() {
        val fine = says("Hello")
        assertEquals(ModelTrouble.NOT_CHOSEN, trouble(fine, LanguageModel()).trouble)
        assertEquals(ModelTrouble.NO_KEY, trouble(fine, key = null).trouble)
        assertEquals(ModelTrouble.KEY_REFUSED, trouble(HttpAnswer(401, "bad key")).trouble)
        assertEquals(ModelTrouble.KEY_REFUSED, trouble(fine, key = "k-\u0441ecret").trouble, "a Cyrillic letter in it")
        assertEquals(ModelTrouble.LIMIT_REACHED, trouble(HttpAnswer(429, "slow down")).trouble)
        assertEquals(ModelTrouble.LIMIT_REACHED, trouble(HttpAnswer(402, "top up")).trouble)
        assertEquals(ModelTrouble.NO_ANSWER, trouble(HttpAnswer(503, "overloaded")).trouble)
        val callOfNothing = """{"choices":[{"message":{"tool_calls":[{"id":"1"}]}}]}"""
        for (odd in listOf("<html>", "{}", """{"choices":[]}""", """{"choices":"none"}""", "[]", callOfNothing)) {
            assertEquals(ModelTrouble.UNEXPECTED_ANSWER, trouble(HttpAnswer(200, odd)).trouble, odd)
        }
        for (status in listOf(400, 403, 404, 422)) {
            val refused = trouble(HttpAnswer(status, "no such model"))
            assertEquals(ModelTrouble.QUESTION_REFUSED, refused.trouble, "$status")
            assertContains(refused.details, "no such model")
        }
    }

    @Test
    fun anAnswerThatBrokeOffIsNotSaidAsIfItWereWhole() {
        fun endedBy(reason: String) =
            says("Take the pills only if").let {
                it.copy(body = it.body.replace("{\"message\"", "{\"finish_reason\":\"$reason\",\"message\""))
            }

        for (reason in listOf("insufficient_system_resource", "aborted", "error")) {
            val trouble = trouble(endedBy(reason))
            assertEquals(ModelTrouble.NO_ANSWER, trouble.trouble, reason)
            assertContains(trouble.details, reason)
        }
        assertEquals(ModelTrouble.DECLINED, trouble(endedBy("content_filter")).trouble)
        for (reason in listOf("stop", "length", "a word of its own")) {
            val answer = ChatModel(settings, ScriptedService(endedBy(reason))) { "k" }.answer(emptyList(), emptyList())
            assertEquals("Take the pills only if", answer.text, reason)
        }
    }

    @Test
    fun noConnectionIsNotAWrongKey() {
        val offline = ChatModel(settings, { throw UnknownHostException("example.com") }) { "k" }

        val trouble = assertFailsWith<ModelException> { offline.answer(emptyList(), emptyList()) }

        assertEquals(ModelTrouble.NO_ANSWER, trouble.trouble)
        assertEquals("example.com", trouble.details, "it may be the address that is misspelt")
    }

    @Test
    fun theKeyIsInNoErrorAnyoneCouldReadOverAShoulder() {
        for (answer in listOf(HttpAnswer(401, "bad key k\\/secret"), HttpAnswer(200, "Bearer k/secret is no JSON"))) {
            val trouble = trouble(answer, key = "k/secret")
            assertFalse("secret" in trouble.message.orEmpty() + trouble.details, answer.body)
        }
    }
}
