package com.dchernykh.healthyalice.mobile.update

import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageInstaller.SessionParams
import com.dchernykh.healthyalice.core.net.HttpRequest
import com.dchernykh.healthyalice.core.update.Release
import com.dchernykh.healthyalice.mobile.AssistantApp
import com.dchernykh.healthyalice.mobile.BuildConfig
import com.dchernykh.healthyalice.mobile.secrets.SecretStore
import com.dchernykh.healthyalice.mobile.watch.Watches
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection

enum class Update {
    /** Nobody has looked yet, or it was put off. */
    UNKNOWN,
    LOOKING,
    NEWEST,
    INSTALLING,

    /** GitHub does not show the releases of a private repository without a token. */
    NO_ACCESS,
    FAILED,
}

/** Brings both apps to the newest release of the repository this one was built from. */
class Updater(
    private val app: AssistantApp,
) {
    private val mutableState = MutableStateFlow(Update.UNKNOWN)
    val state: StateFlow<Update> = mutableState.asStateFlow()

    /** An app built on a developer's machine follows nobody. */
    val isOn get() = BuildConfig.REPOSITORY.isNotEmpty()

    private val oneAtATime = Mutex()

    /** What is downloaded. None of it stays, least of all the half of a file that has just filled the phone. */
    private val files = File(app.cacheDir, "update")

    /**
     * False when it is worth trying again later. When this app itself is updated, Android ends it here, which is put
     * off while it [isBusy].
     */
    suspend fun update(isBusy: () -> Boolean = { false }): Boolean =
        oneAtATime.withLock {
            mutableState.value = Update.LOOKING
            mutableState.value =
                try {
                    withContext(Dispatchers.IO) { bringUpToDate(isBusy) }
                } catch (_: IOException) {
                    Update.FAILED
                } finally {
                    files.deleteRecursively()
                }
            mutableState.value !in AGAIN
        }

    /** Android could not install it, or the owner said no. */
    fun notInstalled() {
        mutableState.value = Update.FAILED
    }

    private suspend fun bringUpToDate(isBusy: () -> Boolean): Update {
        val answer = app.http.ask(HttpRequest(Release.latestUrl(BuildConfig.REPOSITORY), headers("application/json")))
        if (answer.status in NO_ACCESS) return Update.NO_ACCESS
        val release = Release.parse(answer.body).takeIf { answer.isSuccess } ?: throw IOException("No release")
        // The watch first: once this app is updated, nobody is left here to do it.
        Watches(app).update(release.version) { download(release.watchApp, "wear.apk") }
        if (release.version <= BuildConfig.VERSION_CODE) return Update.NEWEST
        val newApp = download(release.phoneApp, "mobile.apk")
        // That took a while, and music, an answer or a reminder may have begun.
        return if (isBusy()) Update.UNKNOWN else install(newApp)
    }

    private fun headers(accept: String): Map<String, String> {
        val token = app.secrets.read(SecretStore.UPDATES)
        return mapOf("Accept" to accept) + token?.let { mapOf("Authorization" to "Bearer $it") }.orEmpty()
    }

    /** GitHub answers with the file or with the address of its storage, which is asked without the token. */
    private fun download(
        url: String,
        name: String,
    ): File {
        files.mkdirs()
        val file = File(files, name)

        fun save(answer: HttpURLConnection) {
            if (answer.responseCode != HttpURLConnection.HTTP_OK) throw IOException("$name: ${answer.responseCode}")
            file.outputStream().use { answer.inputStream.copyTo(it) }
        }
        val storage =
            app.http.open(HttpRequest(url, headers("application/octet-stream"))) { answer ->
                answer.getHeaderField("Location").also { if (it == null) save(answer) }
            }
        if (storage != null) app.http.open(HttpRequest(storage), ::save)
        return file
    }

    /** Android itself refuses a file that another key has signed. */
    private fun install(file: File): Update {
        val installer = app.packageManager.packageInstaller
        // One that still waits for the owner's word holds the whole app, and Android keeps fifty of them at most.
        installer.mySessions.forEach {
            result(it.sessionId).cancel()
            installer.abandonSession(it.sessionId)
        }
        val params = SessionParams(SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(app.packageName)
        params.setRequireUserAction(SessionParams.USER_ACTION_NOT_REQUIRED)
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("app", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            session.commit(result(id).intentSender)
        }
        return Update.INSTALLING
    }

    /** Android fills in what came of it, so the intent has to be a mutable one. */
    private fun result(id: Int) =
        PendingIntent.getBroadcast(app, id, Intent(app, InstallReceiver::class.java), PendingIntent.FLAG_MUTABLE)

    private companion object {
        val NO_ACCESS = setOf(401, 403, 404)
        val AGAIN = setOf(Update.FAILED, Update.UNKNOWN)
    }
}
