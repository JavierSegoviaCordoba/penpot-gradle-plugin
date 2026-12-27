package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.project.test.extensions.GradleProjectTest
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldContainExactly
import kotlin.test.Test

/** Every text goes through one, which is the only one that can cut it. */
internal class PenpotBaseTextTest : GradleProjectTest() {

    @Test
    fun `the texts of the components and of the screens are the base text 1`() {
        screensProject { generate ->
            generate.generateFiles()
            val files: List<String> = generate.generatedFiles().map { it.removeSuffix(".kt") }
            fun with(text: String): List<String> = files.filter { text in generate.generated(it) }
            with("BasicText(").shouldContainExactly("SampleBaseText")
            val calls: List<String> = with(" SampleBaseText(") - "SampleBaseText"
            calls.any { it.endsWith("Screen") }.shouldBeTrue()
            calls.any { "Screen" !in it }.shouldBeTrue()
        }
    }
}
