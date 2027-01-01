plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
    alias(libs.plugins.kover)
}

// Deliberately a plain Kotlin/JVM module, not an Android one: what can be decided without a device is
// decided here, where fast JVM tests reach it instead of an emulator.
kotlin {
    jvmToolchain(17)
}

ktlint {
    android.set(false)
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
}

kover {
    reports {
        verify {
            rule {
                minBound(80)
            }
        }
    }
}

// The tests load the repository's own harness, so a broken one fails here, before any app is built from it.
tasks.test {
    inputs.dir(rootProject.file("harness")).withPropertyName("harness").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("harness", rootProject.file("harness").path)
    // Whoever wrote the harness reads in the log of the build what is wrong with it, not only that something is.
    testLogging.setExceptionFormat("full")
}

listOf("runtimeClasspath", "testRuntimeClasspath").forEach { configurationName ->
    configurations.matching { it.name == configurationName }.configureEach {
        resolutionStrategy.activateDependencyLocking()
    }
}

dependencies {
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.kotlin.test)
}
