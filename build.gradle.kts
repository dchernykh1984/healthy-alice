// Plugins are declared here (without applying them) so that each module can opt in via the
// version catalog aliases.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.kover) apply false
}

// One number names a version: how many commits `main` holds. No file in the repository carries it, so a
// copy that pulls this repository's changes never meets a conflict over a version or a changelog. The
// release workflow passes it in; a build on a developer's machine is version 1 and never updates itself.
extra["versionNumber"] = System.getenv("VERSION_NUMBER")?.toInt() ?: 1
