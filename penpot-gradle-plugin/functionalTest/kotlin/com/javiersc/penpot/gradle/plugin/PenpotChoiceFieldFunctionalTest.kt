package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.testkit.test.extensions.GradleTestKitTest
import com.javiersc.penpot.gradle.plugin.internal.ChoiceAreaImports
import com.javiersc.penpot.gradle.plugin.internal.PenpotClickEffects
import com.javiersc.penpot.gradle.plugin.internal.PenpotGeneratedFile
import com.javiersc.penpot.gradle.plugin.internal.PenpotLibraries
import com.javiersc.penpot.gradle.plugin.internal.choiceArea
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import java.io.File
import kotlin.test.Test
import org.gradle.testkit.runner.TaskOutcome

/** The generated field to choose from, in a window: its list opens next to all of it. */
internal class PenpotChoiceFieldFunctionalTest : GradleTestKitTest() {

    @Test
    fun `the list opens next to the field, whatever was clicked before 1`() {
        gradleTestKitTest("penpot-choice-field") {
            val sources: File = projectDir.resolve("src/main/kotlin").apply { mkdirs() }
            val clicks: PenpotGeneratedFile = PenpotClickEffects.file("Sample", Package) { null }
            sources.resolve(clicks.fileName).writeText(clicks.content)
            sources.resolve("Choice.kt").writeText(choice())
            val composeVersion: String = PenpotLibraries.ofTests().first().substringAfterLast(":")
            gradlew("test", "-Pcompose.version=$composeVersion", "--no-scan")
                .task(":test")
                .shouldNotBeNull()
                .outcome
                .shouldBe(TaskOutcome.SUCCESS)
        }
    }

    private fun choice(): String {
        val imports: String = ChoiceAreaImports.sorted().joinToString("\n") { "import $it" }
        // Its test is in another file
        val area: String =
            choiceArea("Sample")
                .replace("private fun Modifier.choiceArea", "internal fun Modifier.choiceArea")
        return "package $Package\n\n$imports\n\n$area"
    }

    private companion object {
        const val Package: String = "com.example.design"
    }
}
