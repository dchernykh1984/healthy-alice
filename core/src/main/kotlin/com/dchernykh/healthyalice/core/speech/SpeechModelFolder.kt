package com.dchernykh.healthyalice.core.speech

import com.dchernykh.healthyalice.core.harness.SpeechModel
import com.dchernykh.healthyalice.core.net.HttpRequest
import com.dchernykh.healthyalice.core.net.PlatformHttp
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** What the harness's address gives is not what its SHA-256 says. Only another harness mends it. */
class WrongModelException(
    message: String,
) : IOException(message)

/**
 * The neural network that recognises speech, downloaded once and kept apart from the app.
 *
 * Apart, because it weighs several times more than the app and never changes: an update of the app, which a change
 * of one word in the harness brings, must not carry it along every time.
 */
class SpeechModelFolder(
    private val root: File,
    private val wanted: SpeechModel,
    private val http: PlatformHttp,
) {
    /** Named by what is in it, so a harness that names another model is never served the old one. */
    val folder = File(root, wanted.sha256)

    val isInstalled get() = folder.isDirectory

    private var mistake: WrongModelException? = null

    /**
     * Blocks for as long as the download takes. Throws [IOException] and leaves nothing half done behind. After a
     * [WrongModelException] it does not ask again until the app starts anew.
     */
    fun install(onPercent: (Int) -> Unit = {}) {
        if (isInstalled) return
        mistake?.let { throw it }
        // Another language's model, or what an interrupted download left.
        root.deleteRecursively()
        root.mkdirs()
        try {
            val archive = File(root, "model.zip")
            val sha256 = download(archive, onPercent)
            if (sha256 != wanted.sha256) refuse(sha256)
            val draft = File(root, "draft")
            archive.inputStream().use { unpack(it, draft) }
            archive.delete()
            // The last step: a folder with the right name is always whole.
            if (!draft.renameTo(folder)) throw IOException("Cannot move the model to $folder")
        } finally {
            // Half a model may be what has just filled the phone.
            if (!isInstalled) root.deleteRecursively()
        }
    }

    private fun refuse(sha256: String): Nothing =
        throw WrongModelException("${wanted.url} is not the file the harness names: its SHA-256 is $sha256")
            .also { mistake = it }

    /** Returns the SHA-256 of what came. */
    private fun download(
        archive: File,
        onPercent: (Int) -> Unit,
    ): String {
        val digest = MessageDigest.getInstance("SHA-256")
        http.open(HttpRequest(wanted.url)) { answer ->
            val status = answer.responseCode
            if (status != HttpURLConnection.HTTP_OK) throw IOException("${wanted.url}: $status")
            val length = answer.contentLengthLong
            archive.outputStream().use { file ->
                answer.inputStream.copyTo(file, digest) { copied ->
                    if (length > 0) onPercent((copied * 100 / length).toInt())
                }
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun InputStream.copyTo(
        file: OutputStream,
        digest: MessageDigest,
        onCopied: (Long) -> Unit,
    ) {
        val buffer = ByteArray(64 * 1024)
        var copied = 0L
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            file.write(buffer, 0, count)
            digest.update(buffer, 0, count)
            copied += count
            onCopied(copied)
        }
    }

    /** Without the one folder everything in the archive is in. */
    private fun unpack(
        archive: InputStream,
        into: File,
    ) {
        ZipInputStream(archive.buffered()).use { zip ->
            generateSequence { zip.nextEntry }.filterNot { it.isDirectory }.forEach { entry ->
                val file = File(into, entry.name.substringAfter('/'))
                // An archive may name a file outside its folder.
                val inside = file.canonicalFile.startsWith(into.canonicalFile)
                if (!inside) throw IOException("${entry.name} leads elsewhere")
                file.parentFile?.mkdirs()
                file.outputStream().use { zip.copyTo(it) }
            }
        }
    }
}
