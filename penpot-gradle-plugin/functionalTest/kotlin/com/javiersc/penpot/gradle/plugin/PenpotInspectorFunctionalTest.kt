package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.testkit.test.extensions.GradleTestKitTest
import com.javiersc.penpot.gradle.plugin.internal.PenpotLibraries
import com.javiersc.penpot.gradle.plugin.internal.inspector.PenpotInspectorConfig
import com.javiersc.penpot.gradle.plugin.internal.inspector.PenpotInspectorFiles
import com.javiersc.penpot.gradle.plugin.internal.inspector.PenpotInspectorPieces
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import java.io.File
import kotlin.test.Test
import org.gradle.testkit.runner.TaskOutcome

/** The generated inspector, over a small shop in a window: it is used as a person does. */
internal class PenpotInspectorFunctionalTest : GradleTestKitTest() {

    @Test
    fun `the inspector says the screen and the component that is clicked 1`() {
        gradleTestKitTest("penpot-inspector") {
            val sources: File = projectDir.resolve("src/main/kotlin").apply { mkdirs() }
            PenpotInspectorFiles("com.example.design").inspector(config, pieces).forEach {
                sources.resolve(it.fileName).writeText(it.content)
            }
            // The one that the plugin adds to the projects
            val composeVersion: String = PenpotLibraries.ofTests().first().substringAfterLast(":")
            gradlew("test", "-Pcompose.version=$composeVersion", "--no-scan")
                .task(":test")
                .shouldNotBeNull()
                .outcome
                .shouldBe(TaskOutcome.SUCCESS)
        }
    }

    private val config =
        PenpotInspectorConfig(
            server = "https://penpot.example.com",
            storybook = "http://localhost:6006",
            repository = "john-doe/shop",
            template = "design.md",
        )

    private val pieces =
        PenpotInspectorPieces(
            components =
                listOf(
                    component("OrderCard", group = "Cards"),
                    component("DialogCard", group = "Cards"),
                    component("PrimaryButton", group = "Buttons", storybook = "primary--story"),
                ),
            screens = listOf(screen("Orders"), screen("Pay", isOverlay = true)),
        )

    private fun component(
        name: String,
        group: String,
        storybook: String? = null,
    ): PenpotInspectorPieces.Component =
        PenpotInspectorPieces.Component(
            function = name,
            group = group,
            penpot = "${config.server}/${name.lowercase()}",
            storybook = storybook?.let { "${config.storybook}/?path=/story/$it" },
        )

    private fun screen(name: String, isOverlay: Boolean = false): PenpotInspectorPieces.Screen =
        PenpotInspectorPieces.Screen(
            function = name,
            name = name,
            width = "wide",
            isOverlay = isOverlay,
            penpot = "${config.server}/${name.lowercase()}",
        )
}
