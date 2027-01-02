package com.dchernykh.healthyalice.core.harness

import com.dchernykh.healthyalice.core.memory.MemoryFile
import com.dchernykh.healthyalice.core.music.ControlMusic
import com.dchernykh.healthyalice.core.music.WrittenMusic
import com.dchernykh.healthyalice.core.tools.Forget
import com.dchernykh.healthyalice.core.tools.Remember
import com.dchernykh.healthyalice.core.tools.Remind
import java.io.File
import java.time.Clock
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The harness as a folder on disk, which is how the owner of a copy writes it. */
class FolderFiles(
    private val folder: File,
) : HarnessFiles {
    override fun read(path: String) = File(folder, path).readText()

    override fun list(folder: String) =
        File(this.folder, folder)
            .list()
            .orEmpty()
            .toList()
}

/** The harness as a few strings, for what the repository's own one does not show. */
class MapFiles(
    private val files: Map<String, String>,
) : HarnessFiles {
    override fun read(path: String) = files.getValue(path)

    override fun list(folder: String) =
        files.keys.filter { it.startsWith("$folder/") }.map { it.removePrefix("$folder/") }
}

class HarnessTest {
    private val settings =
        """
        {
          "name": "Jarvis",
          "language": "en-US",
          "stopWords": ["stop"],
          "speech": { "url": "https://example.com/model.zip", "sha256": "${"0a".repeat(32)}" },
          "model": { "baseUrl": "https://example.com/v1", "name": "some-model" }
        }
        """.trimIndent()

    private fun load(
        settings: String = this.settings,
        vararg others: Pair<String, String>,
    ) = Harness.load(MapFiles(mapOf("harness.json" to settings, *others)))

    private fun refusal(settings: String) = assertFailsWith<HarnessException> { load(settings) }.message.orEmpty()

    @Test
    fun theHarnessOfThisRepositoryLoads() {
        val harness = Harness.load(FolderFiles(File(System.getProperty("harness"))))

        assertTrue(harness.settings.name.isNotBlank())
        assertTrue(harness.instructions.isNotBlank(), "an assistant without instructions has no character")
    }

    @Test
    fun everyInstructionFileIsReadInTheOrderOfItsName() {
        val harness =
            load(
                settings,
                "instructions/2-family.md" to "Lucy is a friend.\n",
                "instructions/1-character.md" to "Be brief.\n",
                "instructions/notes.txt" to "not an instruction",
            )

        assertEquals("Be brief.\n\nLucy is a friend.", harness.instructions)
    }

    @Test
    fun everyToolFileIsReadAndItsKeysAreNamed() {
        fun tool(
            name: String,
            secret: String,
        ) = """{"name":"$name","description":"d","url":"https://example.com/?key={secret:$secret}"}"""

        val harness = load(settings, "tools/b.json" to tool("bus", "city"), "tools/a.json" to tool("air", "air"))

        assertEquals(listOf("air", "bus"), harness.tools.map { it.name })
        assertEquals(setOf("air", "city"), harness.secrets)
        val twice =
            assertFailsWith<HarnessException> {
                load(settings, "tools/a.json" to tool("bus", "a"), "tools/b.json" to tool("bus", "b"))
            }
        assertContains(twice.message.orEmpty(), "bus")
        val broken = assertFailsWith<HarnessException> { load(settings, "tools/a.json" to tool("Bus stop", "a")) }
        assertContains(broken.message.orEmpty(), "harness/tools/a.json")
    }

    /** A service refuses two tools of one name, and with them every question. */
    @Test
    fun aToolCannotTakeTheNameOfOneTheAppBrings() {
        val memory = MemoryFile(File("nowhere"))
        val ofTheMemory = listOf(Remember(memory), Forget(memory), Remind(memory, Clock.systemUTC()))

        for (name in (ofTheMemory + ControlMusic(WrittenMusic())).map { it.name }) {
            val tool = """{"name":"$name","description":"d","url":"https://example.com/"}"""
            val refused = assertFailsWith<HarnessException>(name) { load(settings, "tools/a.json" to tool) }
            assertContains(refused.message.orEmpty(), "[$name]")
        }
    }

    @Test
    fun aKeyWrittenIntoTheHarnessIsRefusedByName() {
        // Everything in the folder is packed into the app in the clear.
        val withKey = settings.replace("\"name\": \"some-model\"", "\"name\": \"some-model\", \"apiKey\": \"sk-123\"")

        // The whole of it is what the log of a failed build shows.
        val shown = assertFailsWith<HarnessException> { load(withKey) }.stackTraceToString()

        assertContains(shown, "harness/harness.json")
        assertContains(shown, "apiKey")
        assertFalse("sk-123" in shown, shown)
    }

    @Test
    fun aKeyAmongWhatIsSentToTheModelIsRefusedToo() {
        fun with(extra: String) =
            settings.replace("\"name\": \"some-model\"", "\"name\": \"some-model\", \"extra\": $extra")

        for (name in listOf("api_key", "X-Auth-Token", "app_id", "appid")) {
            assertContains(refusal(with("{\"$name\": \"sk-123\"}")), "[$name]")
        }
        assertContains(refusal(with("{\"proxy\": [{\"Authorization\": \"Bearer sk-123\"}]}")), "[Authorization]")

        val harmless = """{"max_tokens": 500, "prompt_cache_key": "jarvis", "author": "Lucy", "keywords": "home"}"""
        assertEquals(
            4,
            load(with(harmless))
                .settings.model.extra.size,
        )
    }

    @Test
    fun aHarnessWithoutAChosenModelIsWholeAndSaysSo() {
        val harness = load(settings.replace("https://example.com/v1", "").replace("some-model", ""))

        assertFalse(harness.settings.model.isChosen)
        assertTrue(load().settings.model.isChosen)
    }

    private fun model(written: String) = settings.replace("\"baseUrl\": \"https://example.com/v1\"", written)

    @Test
    fun aServiceTheAppKnowsNeedsNothingButItsName() {
        val deepSeek = load(model("\"service\": \"DeepSeek\"")).settings.model

        assertTrue(deepSeek.isChosen)
        assertEquals("https://api.deepseek.com", deepSeek.address)
        assertEquals("""{"type":"disabled"}""", deepSeek.parameters["thinking"].toString(), "it answers at once")

        val own = """"service": "openai", "baseUrl": "https://example.com/v1/","""
        val changed = load(model("""$own "extra": { "reasoning_effort": "low", "top_p": 1 }""")).settings.model
        assertEquals("https://example.com/v1", changed.address)
        assertEquals("example.com", changed.host, "the same key opens every path of it")
        assertEquals("""{reasoning_effort="low", top_p=1}""", changed.parameters.toString(), "the owner's word is last")

        val without = load(model(""""service": "openai", "extra": { "reasoning_effort": null }""")).settings.model
        assertTrue(without.parameters.isEmpty(), "what an older model does not know is taken out")
    }

    @Test
    fun aModelThatIsHalfChosenDoesNotBuild() {
        assertContains(refusal(model("\"service\": \"deepsek\"")), "deepseek, openai")
        assertContains(refusal(model("\"service\": \"\"")), "\"service\"")
        assertContains(refusal(model("\"service\": \"openai\"").replace("some-model", "")), "\"name\"")
    }

    @Test
    fun eachMistakeIsNamedInWordsTheOwnerCanActOn() {
        assertContains(refusal(settings.replace("Jarvis", " ")), "name")
        assertContains(refusal(settings.replace("en-US", "?")), "language")
        assertContains(refusal(settings.replace("\"stop\"", "")), "stopWords")
        assertContains(refusal(settings.replace("0a0a", "0A0A")), "SHA-256")
        assertContains(refusal(settings.replace("https://example.com/model", "http://example.com/model")), "https")
        assertContains(refusal(settings.replace("https://example.com/v1", "http://example.com/v1")), "baseUrl")
        assertContains(refusal(settings.replace("\"name\": \"Jarvis\",", "")), "name")
    }
}
