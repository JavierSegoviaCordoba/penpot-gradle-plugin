package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.project.test.extensions.GradleProjectTest
import com.javiersc.penpot.gradle.plugin.internal.PenpotGeneratedComponents
import com.javiersc.penpot.gradle.plugin.tasks.PenpotGenerateTask
import com.javiersc.penpot.gradle.plugin.tasks.design
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.maps.shouldContainKey
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test
import org.gradle.api.InvalidUserDataException
import org.gradle.api.Project
import org.gradle.kotlin.dsl.getByType

/** The inspector of the design: in no build that doesn't ask for it. */
internal class PenpotInspectorTest : GradleProjectTest() {

    private val files: Map<String, String> =
        BlueprintVersion(
                mapOf(
                    SampleFileId to UnderConstructionFiles.library().withTokens(),
                    ScreensFileId to UnderConstructionFiles.linked("Screens") { true },
                )
            )
            .files()
            .mapValues { (_, json) -> json.replaceFirst("{", "{\"teamId\": \"team\",") }

    @Test
    fun `a build that doesn't ask for it has the same code and the call that draws the app 1`() {
        val without: Map<String, String> = blueprintGeneration(files)
        val asked: Map<String, String> =
            blueprintGeneration(
                files,
                penpot = {
                    inspector {
                        it.storybook("http://localhost:6006")
                        it.issues("john-doe/shop")
                    }
                },
                generate = {
                    // Nothing of what it links to is an input of the code
                    inspector.server.isPresent.shouldBeFalse()
                    inspector.storybook.isPresent.shouldBeFalse()
                    inspector.repository.isPresent.shouldBeFalse()
                },
            )
        without.values.joinToString().shouldNotContain("nspect")
        (asked - Root).shouldBe(without)
        asked.getValue(Root).shouldContain("{\n    content()\n}\n")
    }

    @Test
    fun `the components and the screens say where they are and what they are in Penpot 1`() {
        val generated: Map<String, String> =
            blueprintGeneration(
                files,
                penpot = {
                    server("https://penpot.example.com")
                    inspector {
                        it.isActive.set(true)
                        it.storybook("http://localhost:6006")
                        it.issues("john-doe/shop", template = "design.md")
                    }
                },
                generate = { storybook.set(true) },
            )
        generated.shouldContainKey(Root)
        code(generated, "Sidebar")
            .shouldContain(
                ") {\n" +
                    "    @Suppress(\"NAME_SHADOWING\")\n" +
                    "    val modifier: Modifier = " +
                    "modifier.penpotInspected(PenpotInspectedComponents.Sidebar)\n"
            )
        with(code(generated, "TripsScreen")) {
            shouldContain(
                "modifier = Modifier.penpotInspected(PenpotInspectedScreens.TripsScreenWide)"
            )
            shouldContain(
                "modifier = Modifier.penpotInspected(PenpotInspectedScreens.TripsScreenNarrow)"
            )
        }
        val address = "https://penpot.example.com/#/workspace?team-id=team&file-id="
        code(generated, "PenpotInspectedComponents")
            .shouldContain(
                """
                |    val Sidebar: PenpotInspectedComponent
                |        get() =
                |            PenpotInspectedComponent(
                |                name = "Sidebar",
                |                group = "Navigation",
                |                penpot = "$address$SampleFileId&page-id=page&board-id=sidebar",
                |                storybook = "http://localhost:6006/?path=/story/components-navigation-sidebar--story",
                |            )
                |"""
                    .trimMargin()
            )
        code(generated, "PenpotInspectedScreens")
            .shouldContain(
                """
                |    val ShareOverlayNarrow: PenpotInspectedScreen
                |        get() =
                |            PenpotInspectedScreen(
                |                name = "Share",
                |                width = "narrow",
                |                isOverlay = true,
                |                penpot = "$address$ScreensFileId&page-id=page&board-id=share-sheet-narrow",
                |            )
                |"""
                    .trimMargin()
            )
        with(code(generated, "PenpotInspectorSettings")) {
            shouldContain("repository: String? = \"john-doe/shop\"")
            shouldContain("template: String? = \"design.md\"")
        }
    }

    @Test
    fun `the official components and the calendars say it only once 1`() {
        fun once(code: PenpotGeneratedComponents, component: String, times: Int = 1) {
            val file: String = code.files.single { it.fileName == "$component.kt" }.content
            file
                .split(".penpotInspected(PenpotInspectedComponents.$component)")
                .size
                .shouldBe(times + 1)
        }
        componentsProject(
            "material3",
            tokens = "style-tokens",
            components = { material3(themeGroup = "Style", theme = "Material") },
        ) {
            once(inspected(it), "Bar")
        }
        screensProject(components = "scaled-calendar-components") {
            // The month, and the months of every year
            once(inspected(it), "Month", times = 2)
        }
    }

    @Test
    fun `it is off until the build asks for it and its repository is one of GitHub 1`() {
        screensProject(penpot = { inspector() }) { generate ->
            generate.inspector.enabled.get().shouldBe(true)
            generate.inspector.active.get().shouldBe(false)
            shouldThrow<InvalidUserDataException> {
                    extensions
                        .getByType<PenpotExtension>()
                        .inspector
                        .issues("https://github.com/john-doe/shop")
                }
                .message
                .shouldContain("`https://github.com/john-doe/shop` isn't a repository of GitHub")
        }
    }

    private fun Project.inspected(task: PenpotGenerateTask): PenpotGeneratedComponents =
        task
            .design(
                tokens = tokensFile.readText(),
                components = checkNotNull(designSource().components),
                screens = null,
                isInspected = true,
            )
            .components()

    private fun code(generated: Map<String, String>, name: String): String =
        generated.getValue("$Folder/$name.kt")

    private companion object {
        const val Folder: String = "kotlin/com/example/design"

        const val Root: String = "$Folder/PenpotInspector.kt"
    }
}
