import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.internal.os.OperatingSystem

plugins {
    kotlin("jvm")
    kotlin("plugin.compose")
}

val compose: String = providers.gradleProperty("compose.version").get()

val system: String =
    with(OperatingSystem.current()) {
        when {
            isWindows -> "windows"
            isMacOsX -> "macos"
            else -> "linux"
        }
    }

val processor: String = if (System.getProperty("os.arch") == "aarch64") "arm64" else "x64"

dependencies {
    implementation("org.jetbrains.compose.desktop:desktop-jvm-$system-$processor:$compose")
    testImplementation(kotlin("test-junit"))
    testImplementation("org.jetbrains.compose.ui:ui-test-junit4:$compose")
}

// The report of this project is lost with it: what fails has to be in its output
tasks.test { //
    testLogging.exceptionFormat = TestExceptionFormat.FULL
}
