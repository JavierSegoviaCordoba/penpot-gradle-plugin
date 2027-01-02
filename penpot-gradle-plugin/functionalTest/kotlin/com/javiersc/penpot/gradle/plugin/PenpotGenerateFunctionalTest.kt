package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.testkit.test.extensions.GradleTestKitTest
import com.javiersc.penpot.gradle.plugin.internal.PenpotDesignFolder
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import java.io.File
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.gradle.testkit.runner.TaskOutcome

/**
 * What `penpotGenerate` leaves of a design of several files doesn't depend on how many of them are
 * read at the same time, on what was there before, nor on the folder of the project.
 */
internal class PenpotGenerateFunctionalTest : GradleTestKitTest() {

    @Test
    fun `the code is the same with any workers, after any other design and in any folder 1`() {
        gradleTestKitTest("penpot-generate") {
            fun generate(folder: String, vararg arguments: String): TaskOutcome =
                gradlew(
                        "penpotGenerate",
                        "-p",
                        folder,
                        "-x",
                        "penpotDownload",
                        "-Pcache.directory=${projectDir.resolve("cache").invariantSeparatorsPath}",
                        "--no-scan",
                        *arguments,
                    )
                    .task(":penpotGenerate")
                    .shouldNotBeNull()
                    .outcome

            projectDir.writeDesign()
            generate(".", "--max-workers=1", "--build-cache").shouldBe(TaskOutcome.SUCCESS)
            val whole: Map<String, String> = projectDir.generated()
            whole.keys.shouldContain("$Kotlin/RouteScreen.kt")
            whole.keys.shouldContain("$Kotlin/OrdersScreen.kt")
            generate(".", "--max-workers=4", "--rerun").shouldBe(TaskOutcome.SUCCESS)
            projectDir.generated().shouldBe(whole)

            val other: File = projectDir.resolve("other")
            listOf("build.gradle.kts", "settings.gradle.kts").forEach {
                projectDir.resolve(it).copyTo(other.resolve(it))
            }
            other.writeDesign()
            generate("other", "--build-cache").shouldBe(TaskOutcome.FROM_CACHE)
            other.generated().shouldBe(whole)

            projectDir.writeDesign(routes = designFile("Routes"))
            other.writeDesign(routes = designFile("Routes"))
            generate(".").shouldBe(TaskOutcome.SUCCESS)
            other.resolve("build/generated").deleteRecursively()
            generate("other").shouldBe(TaskOutcome.SUCCESS)
            projectDir.generated().keys.shouldNotContain("$Kotlin/RouteScreen.kt")
            projectDir.generated().shouldBe(other.generated())
        }
    }

    private fun File.generated(): Map<String, String> {
        val root: File = resolve("build/generated/penpot")
        return root
            .walk()
            .filter(File::isFile)
            .associate { it.relativeTo(root).invariantSeparatorsPath to it.readText() }
            .toSortedMap()
    }

    /** The design in the project, as `penpotDownload` leaves it. */
    private fun File.writeDesign(routes: JsonObject = OrdersScreens.routeFile()) {
        val tokens: String =
            checkNotNull(
                    PenpotGenerateFunctionalTest::class
                        .java
                        .getResource("/penpot-compile/design/tokens.json")
                )
                .readText()
        val files: List<JsonObject> =
            listOf(
                OrdersLibrary.file(Json.parseToJsonElement(tokens) as JsonObject),
                OrdersScreens.orderFile(),
                routes,
            )
        val folder = PenpotDesignFolder(resolve("build/penpot/design"))
        val ids: List<String> = files.indices.map { "00000000-0000-0000-0000-00000000000${it + 1}" }
        folder.write(ids.map { PenpotDesignFolder.Entry(id = it, name = it, file = "$it.json") })
        ids.zip(files).forEach { (id, json) -> folder.jsonFile(id).writeText(json.toString()) }
    }

    private companion object {
        const val Kotlin: String = "kotlin/com/example/design"
    }
}
