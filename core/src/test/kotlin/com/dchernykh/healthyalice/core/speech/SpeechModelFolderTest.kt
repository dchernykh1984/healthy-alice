package com.dchernykh.healthyalice.core.speech

import com.dchernykh.healthyalice.core.harness.SpeechModel
import com.dchernykh.healthyalice.core.net.PlatformHttp
import com.sun.net.httpserver.HttpServer
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpeechModelFolderTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private var served = ByteArray(0)
    private var status = 200
    private var timesAsked = 0
    private val server =
        HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
            createContext("/model.zip") { exchange ->
                timesAsked++
                exchange.sendResponseHeaders(status, served.size.toLong())
                exchange.responseBody.use { it.write(served) }
            }
            start()
        }

    private val root by lazy { File(temporary.root, "speech") }

    private fun archive(vararg files: Pair<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("some-model-0.1/"))
            files.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
            }
        }
        return bytes.toByteArray()
    }

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun model(sha256: String = sha256(served)) =
        SpeechModelFolder(
            root,
            SpeechModel("http://${server.address.hostString}:${server.address.port}/model.zip", sha256),
            PlatformHttp(),
        )

    @AfterTest
    fun stop() = server.stop(0)

    @Test
    fun theModelIsUnpackedWithoutTheFolderItCameIn() {
        served = archive("some-model-0.1/am/final.mdl" to "weights", "some-model-0.1/conf/mfcc.conf" to "rate")
        val percents = mutableListOf<Int>()
        val model = model()
        assertFalse(model.isInstalled)

        model.install { percents += it }

        assertTrue(model.isInstalled)
        assertEquals("weights", File(model.folder, "am/final.mdl").readText())
        assertEquals("rate", File(model.folder, "conf/mfcc.conf").readText())
        assertEquals(100, percents.last())
        assertEquals(listOf(model.folder.name), root.list().orEmpty().toList(), "the archive is not kept")
    }

    @Test
    fun anotherFileThanTheHarnessNamesIsNeverUsed() {
        served = archive("some-model-0.1/am/final.mdl" to "weights")
        val model = model(sha256 = "0a".repeat(32))

        assertContains(assertFailsWith<WrongModelException> { model.install() }.message.orEmpty(), "SHA-256")
        assertFalse(model.isInstalled)

        assertFailsWith<WrongModelException> { model.install() }
        assertEquals(1, timesAsked, "the mistake is in the harness, and another 50 MB do not mend it")
    }

    @Test
    fun anArchiveCannotWriteOutsideItsFolder() {
        served = archive("some-model-0.1/../../memory.json" to "gone")

        assertFailsWith<IOException> { model().install() }
        assertFalse(File(temporary.root, "memory.json").exists())
        assertFalse(root.exists(), "what failed half way takes no space")
    }

    @Test
    fun aServiceThatIsDownLeavesRoomForAnotherTry() {
        served = archive("some-model-0.1/am/final.mdl" to "weights")
        status = 503
        val model = model()
        assertFailsWith<IOException> { model.install() }
        assertFalse(model.isInstalled)

        status = 200
        model.install()
        assertTrue(model.isInstalled)
    }

    @Test
    fun theModelOfTheLanguageBeforeMakesRoomForTheNew() {
        served = archive("some-model-0.1/am/final.mdl" to "weights")
        val old = model().apply { install() }.folder
        served = archive("some-model-0.1/am/final.mdl" to "other weights")

        val new = model().apply { install() }.folder

        assertFalse(old.exists())
        assertEquals("other weights", File(new, "am/final.mdl").readText())
    }
}
