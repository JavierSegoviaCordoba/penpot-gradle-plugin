package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.testkit.test.extensions.GradleTestKitTest
import com.javiersc.penpot.gradle.plugin.internal.PenpotDesignFolder
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import java.io.File
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.TaskOutcome

/** The theme, the components, the screens and the strings of a whole design, for the compiler. */
internal class PenpotCompileFunctionalTest : GradleTestKitTest() {

    @Test
    fun `what is generated of a whole design compiles 1`() {
        gradleTestKitTest("penpot-compile") {
            projectDir.writeDesign()
            val build: BuildResult =
                gradlew("compileKotlinJvm", "-x", "penpotDownload", "--stacktrace", "--no-scan")
            build.task(":penpotGenerate").shouldNotBeNull().outcome.shouldBe(TaskOutcome.SUCCESS)
            // Nothing of the design is left out of what is compiled
            projectDir
                .resolve("build/generated/penpot/kotlin/com/example/design")
                .list()
                .orEmpty()
                .toList()
                .shouldContainAll(generated.map { "$it.kt" })
            build.task(":compileKotlinJvm").shouldNotBeNull().outcome.shouldBe(TaskOutcome.SUCCESS)
        }
    }

    private val generated: List<String> =
        listOf("Badge", "Button", "Checkbox", "Day", "Field", "Header", "Month", "OrderCard") +
            listOf("Progress") +
            listOf("SampleTheme", "SampleIcons", "SampleImages", "RouteScreen") +
            listOf("OrdersScreen", "OrderScreen", "CancelOrderOverlay").flatMap {
                listOf(it, "${it}Sample")
            }

    /** The design in the project, as `penpotDownload` leaves it. */
    private fun File.writeDesign() {
        val tokens = Json.parseToJsonElement(resolve("design/tokens.json").readText()) as JsonObject
        val files: Map<String, JsonObject> =
            mapOf(
                "00000000-0000-0000-0000-000000000001" to OrdersLibrary.file(tokens),
                "00000000-0000-0000-0000-000000000002" to OrdersScreens.file(),
            )
        val folder = PenpotDesignFolder(resolve("build/penpot/design"))
        folder.write(
            files.keys.map { PenpotDesignFolder.Entry(id = it, name = it, file = "$it.json") }
        )
        files.forEach { (id, json) -> folder.jsonFile(id).writeText(json.toString()) }
    }
}
