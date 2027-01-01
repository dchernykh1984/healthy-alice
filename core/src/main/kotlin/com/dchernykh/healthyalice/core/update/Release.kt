package com.dchernykh.healthyalice.core.update

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** A version of the apps as the release workflow publishes it. The addresses answer with the file itself. */
data class Release(
    val version: Int,
    val phoneApp: String,
    val watchApp: String,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun latestUrl(repository: String) = "https://api.github.com/repos/$repository/releases/latest"

        /** Null for a release that is not ours to install: another tag, or an app missing from it. */
        fun parse(body: String): Release? {
            val release =
                try {
                    json.decodeFromString<GitHubRelease>(body)
                } catch (_: SerializationException) {
                    return null
                }

            fun address(app: String) = release.assets.firstOrNull { it.name == "healthy-alice-$app.apk" }?.url
            val version = release.tag_name.removePrefix("v").toIntOrNull()
            val phoneApp = address("mobile")
            val watchApp = address("wear")
            return if (version == null || phoneApp == null || watchApp == null) {
                null
            } else {
                Release(version, phoneApp, watchApp)
            }
        }
    }
}

@Serializable
@Suppress("PropertyName", "ConstructorParameterNaming")
private class GitHubRelease(
    val tag_name: String,
    val assets: List<Asset> = emptyList(),
)

@Serializable
private class Asset(
    val name: String,
    /** The API's address, which a token opens; the one for browsers wants a signed-in session. */
    val url: String,
)
