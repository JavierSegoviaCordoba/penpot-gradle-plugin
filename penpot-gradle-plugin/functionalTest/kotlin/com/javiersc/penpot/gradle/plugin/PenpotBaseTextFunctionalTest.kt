package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.testkit.test.extensions.GradleTestKitTest
import com.javiersc.penpot.gradle.plugin.internal.PenpotBaseText
import com.javiersc.penpot.gradle.plugin.internal.PenpotGeneratedFile
import com.javiersc.penpot.gradle.plugin.internal.PenpotLibraries
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import org.gradle.testkit.runner.TaskOutcome

/** The generated base text, drawn in places with more and less room. */
internal class PenpotBaseTextFunctionalTest : GradleTestKitTest() {

    @Test
    fun `no letter of a text is lost without a sign of it 1`() {
        gradleTestKitTest("penpot-base-text") {
            val text: PenpotGeneratedFile = PenpotBaseText.file("Sample", "com.example.design")
            val sources = projectDir.resolve("src/main/kotlin").apply { mkdirs() }
            sources.resolve(text.fileName).writeText(text.content)
            // The one that the plugin adds to the projects
            val composeVersion: String = PenpotLibraries.ofTests().first().substringAfterLast(":")
            gradlew("test", "-Pcompose.version=$composeVersion", "--no-scan")
                .task(":test")
                .shouldNotBeNull()
                .outcome
                .shouldBe(TaskOutcome.SUCCESS)
        }
    }
}
