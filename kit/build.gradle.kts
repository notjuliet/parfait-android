import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// ParfaitKit for Android: no Android in it, so `./gradlew :kit:test` runs on the Mac, in seconds.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        freeCompilerArgs.add("-Xconsistent-data-class-copy-visibility")
    }
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    api(libs.kotlinx.serialization.json)
    api(libs.okhttp)

    testImplementation(libs.kotlin.test)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testRuntimeOnly(libs.junit.launcher)
}

// Against Bluesky itself too, when asked: `PARFAIT_LIVE=1 ./gradlew :kit:test`. Read as a provider, so a change of it
// is a change of the build, and the tests run again rather than being taken from before.
val live = providers.environmentVariable("PARFAIT_LIVE").orElse("")

tasks.test {
    useJUnitPlatform()
    inputs.property("live", live)
    environment("PARFAIT_LIVE", live.get())
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
