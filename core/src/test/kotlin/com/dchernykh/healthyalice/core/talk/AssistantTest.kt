package com.dchernykh.healthyalice.core.talk

import com.dchernykh.healthyalice.core.harness.LanguageModel
import com.dchernykh.healthyalice.core.memory.MemoryFile
import com.dchernykh.healthyalice.core.memory.Repeat
import com.dchernykh.healthyalice.core.model.ChatModel
import com.dchernykh.healthyalice.core.model.ModelException
import com.dchernykh.healthyalice.core.model.ModelTrouble
import com.dchernykh.healthyalice.core.model.ScriptedService
import com.dchernykh.healthyalice.core.model.ScriptedService.Companion.calls
import com.dchernykh.healthyalice.core.model.ScriptedService.Companion.says
import com.dchernykh.healthyalice.core.net.HttpAnswer
import com.dchernykh.healthyalice.core.tools.Forget
import com.dchernykh.healthyalice.core.tools.Remember
import com.dchernykh.healthyalice.core.tools.Remind
import com.dchernykh.healthyalice.core.tools.Tool
import com.dchernykh.healthyalice.core.tools.parameters
import kotlinx.serialization.json.JsonObject
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AssistantTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** A clock the test moves, in a zone half an hour off the others. */
    private class MovingClock(
        var now: Instant = Instant.parse("2027-01-01T16:10:37.251Z"),
    ) : Clock() {
        override fun getZone(): ZoneId = ZoneId.of("Asia/Kolkata")

        override fun withZone(zone: ZoneId) = this

        override fun instant() = now
    }

    private val clock = MovingClock()
    private val file by lazy { File(folder.root, "memory.json") }
    private val memory by lazy { MemoryFile(file) }

    private fun assistant(
        service: ScriptedService,
        vararg more: Tool,
    ) = Assistant(
        instructions = "Be brief.",
        model = ChatModel(LanguageModel(baseUrl = "https://example.com/v1", name = "some-model"), service) { "k" },
        tools = listOf(Remember(memory), Forget(memory), Remind(memory, clock), *more),
        memory = { memory.memory },
        clock = clock,
    )

    private class Broken : Tool {
        override val name = "broken"
        override val description = "Always fails"
        override val parameters = parameters()

        override fun run(arguments: JsonObject): String = throw IOException("no space left")
    }

    @Test
    fun aBirthdayIsKeptForGoodAndRingsEveryYear() {
        val arguments = """{"text":"Lucy's birthday","at":"2027-09-15T09:00","repeat":"yearly"}"""
        val service = ScriptedService(calls("remind" to arguments), says("I will remind you"))

        assertEquals("I will remind you", assistant(service).answer("remind me of Lucy's birthday on 15 September"))

        val kept = MemoryFile(file).memory.reminders.single()
        assertEquals(Repeat.YEARLY, kept.repeat)
        assertEquals(LocalDateTime.parse("2027-09-15T09:00"), kept.next)
        assertContains(service.messages(1).last(), "Set. It rings next at 2027-09-15T09:00")
    }

    @Test
    fun aQuestionAboutTheWeatherLeavesNoTraceOnDisk() {
        assistant(ScriptedService(says("Minus eight"))).answer("what is the weather like")

        assertFalse(file.exists())
        assertTrue(
            folder.root
                .list()
                .orEmpty()
                .isEmpty(),
        )
    }

    @Test
    fun theModelKnowsWhatIsKeptAndWhatTimeItIs() {
        memory.change { it.remember("Lucy is a friend") }
        val service = ScriptedService(says("ok"))

        assistant(service).answer("who is Lucy")

        val system = service.messages(0).first()
        assertEquals(listOf("remember", "forget", "remind"), ScriptedService.toolNames(service.sent(0)))
        assertContains(system, "Be brief.")
        assertContains(system, "1: Lucy is a friend")
        assertContains(system, "Friday, 2027-01-01T21:40, time zone Asia/Kolkata")
    }

    @Test
    fun aFollowUpIsUnderstoodForAFewMinutesAndThenForgotten() {
        val service = ScriptedService(says("Minus eight"), says("Minus four"), says("What do you mean?"))
        val assistant = assistant(service)

        assistant.answer("what is the weather like")
        clock.now += Duration.ofMinutes(2)
        assistant.answer("and tomorrow")
        clock.now += Duration.ofMinutes(11)
        assistant.answer("and then")

        assertEquals(
            listOf("user: what is the weather like", "assistant: Minus eight", "user: and tomorrow"),
            service.messages(1).drop(1),
        )
        assertEquals(listOf("user: and then"), service.messages(2).drop(1))
    }

    @Test
    fun aTurnWithToolsGoesBackExactlyAsTheServiceSentIt() {
        val service = ScriptedService(calls("remember" to """{"text":"x"}"""), says("ok"))

        assistant(service).answer("remember x")

        assertContains(service.requests[1].body.orEmpty(), "\"signature\":\"s-1\"")
    }

    @Test
    fun aToolThatFailsIsToldToTheModelAndNotToTheOwnerAsSuccess() {
        val service =
            ScriptedService(calls("broken" to "{}", "nothing" to "{}", "remember" to "{oops"), says("It failed"))

        assertEquals("It failed", assistant(service, Broken()).answer("do it"))

        val results = service.messages(1).takeLast(3)
        assertContains(results[0], "Not done: no space left")
        assertContains(results[1], "no tool named nothing")
        assertContains(results[2], "not a JSON object")
    }

    @Test
    fun aModelGoingRoundInCirclesIsStopped() {
        val service = ScriptedService(*Array(50) { calls("forget" to """{"id":"7"}""") })

        assertFailsWith<ModelException> { assistant(service).answer("forget it") }
        assertEquals(6, service.requests.size)
    }

    @Test
    fun nothingIsDoneAfterTheOwnerSaidStop() {
        val service = ScriptedService(calls("remember" to """{"text":"x"}"""), says("ok"))
        Thread.currentThread().interrupt()

        assertFailsWith<InterruptedException> { assistant(service).answer("remember x") }
        assertTrue(memory.memory.facts.isEmpty())
    }

    /** Cut off in the middle, as a request to a service is when the owner says "stop". */
    private class CutOff : Tool {
        override val name = "cut_off"
        override val description = "Is interrupted"
        override val parameters = parameters()

        override fun run(arguments: JsonObject): String {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("thread interrupted")
        }
    }

    @Test
    fun stopSaidWhileAToolIsAtWorkEndsTheAnswer() {
        val service = ScriptedService(calls("cut_off" to "{}"), says("ok"))

        assertFailsWith<InterruptedException> { assistant(service, CutOff()).answer("play a song") }
        assertEquals(1, service.requests.size, "the model is not asked what to do next")
    }

    @Test
    fun anEmptyAnswerIsAskedForOnceMoreAndThenOwnedUpTo() {
        for (nothing in listOf("", " ", "\uD83D\uDC4D", "...")) {
            val lapse = ScriptedService(says(nothing), says("It is ten"))
            assertEquals("It is ten", assistant(lapse).answer("what time is it"))
            assertEquals(lapse.messages(0), lapse.messages(1), "the same question, and no empty answer in it")

            val silent = ScriptedService(*Array(9) { says(nothing) })
            val trouble = assertFailsWith<ModelException> { assistant(silent).answer("what time is it") }
            assertEquals(ModelTrouble.UNEXPECTED_ANSWER, trouble.trouble)
            assertEquals(2, silent.requests.size, "the owner pays for each")
        }
    }

    @Test
    fun whatWasDoneBeforeAnEmptyAnswerIsNotDoneTwice() {
        val service = ScriptedService(calls("remember" to """{"text":"Lucy is a friend"}"""), says(""), says("I will"))

        assertEquals("I will", assistant(service).answer("remember that Lucy is a friend"))
        assertEquals(listOf("Lucy is a friend"), memory.memory.facts.map { it.text })
    }

    @Test
    fun aQuestionThatFailedDoesNotSpoilTheNextOne() {
        val service = ScriptedService(HttpAnswer(500, "oops"), says("Hello"))
        val assistant = assistant(service)

        assertFailsWith<ModelException> { assistant.answer("what is the weather like") }
        assistant.answer("hi")

        assertEquals(listOf("user: hi"), service.messages(1).drop(1))
    }
}
