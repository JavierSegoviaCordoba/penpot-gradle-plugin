package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.testkit.test.extensions.GradleTestKitTest
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File
import kotlin.test.Test
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.TaskOutcome

/**
 * A Kotlin Multiplatform project generates its theme and its components from the committed Penpot
 * files, without calling Penpot, and reuses the configuration cache.
 */
internal class PenpotPluginFunctionalTest : GradleTestKitTest() {

    @Test
    fun `generate the theme and the components 1`() {
        gradleTestKitTest("penpot") {
            val arguments: Array<String> =
                arrayOf(
                    "generatePenpotTokens",
                    "generatePenpotComponents",
                    "--configuration-cache",
                    "--no-scan",
                )
            val build: BuildResult = gradlew(*arguments)
            build.outcome(":generatePenpotTokens").shouldBe(TaskOutcome.SUCCESS)
            build.outcome(":generatePenpotComponents").shouldBe(TaskOutcome.SUCCESS)

            val design: String = "com/example/design"
            with(projectDir.resolve("build/generated/penpot/kotlin/$design/SampleTheme.kt")) {
                readText().shouldContain("public object SampleTheme {\n")
                readText().shouldContain("MaterialTheme(")
            }
            val components: File = projectDir.resolve("build/generated/penpotComponents/kotlin")
            components.resolve("$design/Tag.kt").readText().shouldContain("public fun Tag(\n")
            components
                .resolve("$design/StatsCard.kt")
                .readText()
                .shouldContain("    heatmap: @Composable () -> Unit,\n")
            projectDir
                .resolve("build/reports/penpot/components.txt")
                .readText()
                .shouldContain("Generated Penpot components: 2\n")

            val reused: BuildResult = gradlew(*arguments)
            reused.output.shouldContain("Reusing configuration cache")
            reused.outcome(":generatePenpotTokens").shouldBe(TaskOutcome.UP_TO_DATE)
            reused.outcome(":generatePenpotComponents").shouldBe(TaskOutcome.UP_TO_DATE)
        }
    }

    private fun BuildResult.outcome(task: String): TaskOutcome =
        task(task).shouldNotBeNull().outcome
}
