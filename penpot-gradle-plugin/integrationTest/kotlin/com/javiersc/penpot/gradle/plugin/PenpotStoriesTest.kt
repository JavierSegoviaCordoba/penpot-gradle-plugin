package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.project.test.extensions.GradleProjectTest
import com.javiersc.penpot.gradle.plugin.tasks.PenpotGenerateStoriesTask
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.string.shouldContain
import java.io.File
import kotlin.test.Test

internal class PenpotStoriesTest : GradleProjectTest() {

    @Test
    fun `each component has a story that chooses its state 1`() {
        componentsProject(fixture = "stories", tokens = "screens/tokens") {
            val stories: PenpotGenerateStoriesTask =
                tasks
                    .register("stories", PenpotGenerateStoriesTask::class.java) { task ->
                        task.storyTheme.set("com.example.design.SampleTheme")
                        task.kotlinDirectory.set(layout.buildDirectory.dir("stories"))
                    }
                    .get()
            stories.generate(designSource())
            val directory: File = stories.kotlinDirectory.get().asFile
            val files: List<File> = directory.walkTopDown().filter { it.isFile }.toList()
            val story: File = files.first { it.name.endsWith(".story.kt") }
            files.map(File::getName).shouldNotContain("PenpotTesting.kt")
            story.readText().run {
                shouldContain("by story {")
                shouldContain("val state by parameter(listOf(")
                shouldContain("SampleTheme {")
                shouldContain("drawn.content(Modifier.size(board.width.dp, board.height.dp))")
            }
            files.map { it.parentFile.name }.shouldContain("components")
        }
    }
}
