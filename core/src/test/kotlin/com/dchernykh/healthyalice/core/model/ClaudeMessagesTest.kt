package com.dchernykh.healthyalice.core.model

import com.dchernykh.healthyalice.core.harness.LanguageModel
import com.dchernykh.healthyalice.core.memory.Memory
import com.dchernykh.healthyalice.core.net.HttpAnswer
import com.dchernykh.healthyalice.core.talk.Assistant
import com.dchernykh.healthyalice.core.tools.Parameter
import com.dchernykh.healthyalice.core.tools.Tool
import com.dchernykh.healthyalice.core.tools.parameters
import com.dchernykh.healthyalice.core.tools.text
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.time.Clock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ClaudeMessagesTest {
    private val settings = LanguageModel(service = "claude", name = "some-model")

    /** Turns the light on or off, and says what it was told. */
    private object Light : Tool {
        override val name = "light"
        override val description = "Turns the light on or off"
        override val parameters = parameters(Parameter("is", "on or off"))

        override fun run(arguments: JsonObject) = "The light is ${arguments.text("is")}"
    }

    private fun answers(
        ending: String,
        vararg blocks: String,
    ) = HttpAnswer(
        200,
        """{"type":"message","role":"assistant","stop_reason":"$ending","content":[${blocks.joinToString()}]}""",
    )

    private fun text(text: String) = """{"type":"text","text":"$text"}"""

    private fun thought(seal: String) = """{"type":"thinking","thinking":"","signature":"$seal"}"""

    private fun call(
        id: String,
        state: String,
    ) = """{"type":"tool_use","id":"$id","name":"light","input":{"is":"$state"}}"""

    private fun json(text: String) = Json.parseToJsonElement(text)

    @Test
    fun aWholeConversationIsWrittenTheWayClaudeWantsIt() {
        val service =
            ScriptedService(
                answers("tool_use", thought("t1"), text("One moment."), call("c1", "on"), call("c2", "off")),
                answers("end_turn", thought("t2"), text("Blinked")),
                answers("end_turn", text("You are welcome")),
            )
        val assistant =
            Assistant(
                "Be brief.",
                ChatModel(settings, service) { "k-secret" },
                listOf(Light),
                { Memory() },
                Clock.systemUTC(),
            )

        assertEquals("Blinked", assistant.answer("blink"))
        assertEquals("You are welcome", assistant.answer("thank you"))

        val request = service.requests[0]
        assertEquals("https://api.anthropic.com/v1/messages", request.url)
        assertEquals(mapOf("x-api-key" to "k-secret", "anthropic-version" to "2026-10-21"), request.headers)
        val first = service.sent(0)
        assertEquals(setOf("model", "system", "messages", "tools", "output_config", "max_tokens"), first.keys)
        assertEquals(true, first.word("system")?.startsWith("Be brief."))
        val blink = """{"role":"user","content":"blink"}"""
        assertEquals(json("[$blink]"), first["messages"])
        assertEquals(
            json("""[{"name":"light","description":"Turns the light on or off","input_schema":${Light.parameters}}]"""),
            first["tools"],
        )

        val results =
            """
            {"role":"user","content":[
              {"type":"tool_result","tool_use_id":"c1","content":"The light is on"},
              {"type":"tool_result","tool_use_id":"c2","content":"The light is off"}]}
            """
        val calls = "${text("One moment.")},${call("c1", "on")},${call("c2", "off")}"
        val thought = thought("t1")
        assertEquals(
            json("""[$blink,{"role":"assistant","content":[$thought,$calls]},$results]"""),
            service.sent(1)["messages"],
            "a thought goes back as it came while the question lasts",
        )
        assertEquals(
            json(
                """
                [$blink,{"role":"assistant","content":[$calls]},$results,
                 {"role":"assistant","content":[${text("Blinked")}]},{"role":"user","content":"thank you"}]
                """,
            ),
            service.sent(2)["messages"],
            "and is refused under the next one",
        )
    }

    @Test
    fun aRefusalIsNoAnswerWhateverWasSaidBeforeIt() {
        for (said in listOf(emptyArray(), arrayOf(text("First take")))) {
            val service = ScriptedService(answers("refusal", *said))
            val trouble =
                assertFailsWith<ModelException> {
                    ChatModel(settings, service) { "k" }.answer(listOf(Messages.user("hi")), emptyList())
                }
            assertEquals(ModelTrouble.DECLINED, trouble.trouble)
        }
    }

    @Test
    fun aCallThatBrokeOffIsNotCarriedOut() {
        val service = ScriptedService(answers("max_tokens", call("c1", "on")))

        val answer = ChatModel(settings, service) { "k" }.answer(listOf(Messages.user("hi")), listOf(Light))

        assertEquals("light", answer.calls.single().name)
        assertNull(answer.calls.single().arguments)
    }
}
