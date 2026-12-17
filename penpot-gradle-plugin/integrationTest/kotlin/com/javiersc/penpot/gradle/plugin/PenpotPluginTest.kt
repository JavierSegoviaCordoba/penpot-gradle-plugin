package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.project.test.extensions.GradleProjectTest
import com.javiersc.penpot.gradle.plugin.PenpotExtension.Visibility
import com.javiersc.penpot.gradle.plugin.internal.penpotTokenSpec
import com.javiersc.penpot.gradle.plugin.tasks.CheckPenpotComponentsTask
import com.javiersc.penpot.gradle.plugin.tasks.CheckPenpotTokensTask
import com.javiersc.penpot.gradle.plugin.tasks.GeneratePenpotComponentsTask
import com.javiersc.penpot.gradle.plugin.tasks.GeneratePenpotTokensTask
import com.javiersc.penpot.gradle.plugin.tasks.UpdatePenpotComponentsTask
import com.javiersc.penpot.gradle.plugin.tasks.UpdatePenpotTokensTask
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import java.io.File
import kotlin.test.Test
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.named
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

internal class PenpotPluginTest : GradleProjectTest() {

    @Test
    fun `penpot tasks and their wiring 1`() {
        penpotProject {
            dependencyNames("check").shouldContain(CheckPenpotTokensTask.NAME)
            commonMainKotlinDirs()
                .shouldContain(layout.buildDirectory.dir("generated/penpot/kotlin").get().asFile)

            val check: CheckPenpotTokensTask = penpotTask(CheckPenpotTokensTask.NAME)
            check.mustRunAfter
                .getDependencies(check)
                .map(Task::getName)
                .shouldContain(UpdatePenpotTokensTask.NAME)
            val generate: GeneratePenpotTokensTask = penpotTask(GeneratePenpotTokensTask.NAME)
            generate.mustRunAfter
                .getDependencies(generate)
                .map(Task::getName)
                .shouldContain(UpdatePenpotTokensTask.NAME)
        }
    }

    @Test
    fun `penpot defaults 1`() {
        penpotProject {
            val check: CheckPenpotTokensTask = penpotTask(CheckPenpotTokensTask.NAME)
            check.server.get().shouldBe("https://design.penpot.app")
            check.fileId.get().shouldBe(SampleFileId)
            check.tokensFile.get().asFile.shouldBe(tokensFile)

            val update: UpdatePenpotTokensTask = penpotTask(UpdatePenpotTokensTask.NAME)
            update.tokensFile.get().asFile.shouldBe(tokensFile)

            val generate: GeneratePenpotTokensTask = penpotTask(GeneratePenpotTokensTask.NAME)
            generate.tokensFile.get().asFile.shouldBe(tokensFile)
            generate.packageName.get().shouldBe("com.example.sample.design")
            generate.themeName.get().shouldBe("SampleDesign")
            generate.tokenVisibility.get().shouldBe("private")
            generate.material3.get().shouldBe(false)
        }
    }

    @Test
    fun `penpot options 1`() {
        penpotProject(
            penpot = {
                server("https://penpot.example.com")
                fileId(SampleFileId)
                packageName("com.example.design")
                name("Sample")
                tokensFile("design/tokens.json")
                tokenVisibility(Visibility.Internal)
                material3 { material3 ->
                    material3.color("color.danger", slot = "error")
                    material3.typography("type.heading", slot = "headlineMedium")
                    material3.shape("radius.full", slot = "extraLarge")
                }
            }
        ) {
            val check: CheckPenpotTokensTask = penpotTask(CheckPenpotTokensTask.NAME)
            check.server.get().shouldBe("https://penpot.example.com")
            check.tokensFile.get().asFile.shouldBe(projectDir.resolve("design/tokens.json"))

            val generate: GeneratePenpotTokensTask = penpotTask(GeneratePenpotTokensTask.NAME)
            generate.packageName.get().shouldBe("com.example.design")
            generate.themeName.get().shouldBe("Sample")
            generate.tokenVisibility.get().shouldBe("internal")
            generate.material3.get().shouldBe(true)
            generate.material3Colors.get().shouldBe(mapOf("color.danger" to "error"))
            generate.material3Typography.get().shouldBe(mapOf("type.heading" to "headlineMedium"))
            generate.material3Shapes.get().shouldBe(mapOf("radius.full" to "extraLarge"))
        }
    }

    @Test
    fun `penpot components are registered only with components 1`() {
        penpotProject {
            tasks.names.shouldNotContain(GeneratePenpotComponentsTask.NAME)
            tasks.names.shouldNotContain(CheckPenpotComponentsTask.NAME)
            tasks.names.shouldNotContain(UpdatePenpotComponentsTask.NAME)
        }
    }

    @Test
    fun `penpot components tasks and their wiring 1`() {
        penpotProject(
            penpot = {
                fileId(SampleFileId)
                components { components ->
                    components.include("Inputs / tag")
                    components.exclude("Cards / draft")
                    components.iconsGroup("Pictograms")
                    components.customMarks("heatmap")
                    components.strict()
                }
            }
        ) {
            dependencyNames("check").shouldContain(CheckPenpotComponentsTask.NAME)
            commonMainKotlinDirs()
                .shouldContain(
                    layout.buildDirectory.dir("generated/penpotComponents/kotlin").get().asFile
                )
            val generate: GeneratePenpotComponentsTask = componentsTask()
            generate.componentsFile.get().asFile.shouldBe(componentsFile)
            generate.includes.get().shouldBe(listOf("Inputs / tag"))
            generate.excludes.get().shouldBe(listOf("Cards / draft"))
            generate.iconsGroup.get().shouldBe("Pictograms")
            generate.imagesGroup.get().shouldBe("Images")
            generate.customMarks.get().shouldBe(listOf("heatmap"))
            generate.strict.get().shouldBe(true)
            generate.mustRunAfter
                .getDependencies(generate)
                .map(Task::getName)
                .shouldContain(UpdatePenpotComponentsTask.NAME)
            // The theme reads the icons and the images of the components file
            penpotTask<GeneratePenpotTokensTask>(GeneratePenpotTokensTask.NAME)
                .componentsFile
                .files
                .shouldBe(setOf(componentsFile))
        }
    }

    @Test
    fun `penpot adds the compose libraries to common main 1`() {
        penpotProject { commonMainLibraries().shouldBe(ThemeLibraries) }
        penpotProject(penpot = { material3() }) {
            commonMainLibraries().shouldBe(ThemeLibraries + Material3)
        }
        penpotProject(
            penpot = { components { it.material3(themeGroup = "Style", theme = "Material") } }
        ) {
            commonMainLibraries().shouldBe(ThemeLibraries + Material3 + Haze)
        }
    }

    @Test
    fun `penpot tasks skip locally without a token and run in CI 1`() {
        penpotProject {
            val task: Task = penpotTask(CheckPenpotTokensTask.NAME)
            val token: Provider<String> = providers.provider { "token" }
            val noToken: Provider<String> = providers.provider<String> { null }
            val ci: Provider<Boolean> = providers.provider { true }
            val local: Provider<Boolean> = providers.provider { false }

            penpotTokenSpec(task.name, noToken, local).isSatisfiedBy(task).shouldBe(false)
            penpotTokenSpec(task.name, noToken, ci).isSatisfiedBy(task).shouldBe(true)
            penpotTokenSpec(task.name, token, local).isSatisfiedBy(task).shouldBe(true)
        }
    }

    private fun penpotProject(
        penpot: PenpotExtension.() -> Unit = {},
        test: Project.() -> Unit,
    ) {
        gradleProjectTest(name = "sample-design") {
            group = "com.example"
            pluginManager.apply("org.jetbrains.kotlin.multiplatform")
            pluginManager.apply("com.javiersc.penpot")
            extensions.getByType<KotlinMultiplatformExtension>().jvm()
            extensions.getByType<PenpotExtension>().apply {
                fileId(SampleFileId)
                penpot()
            }
            evaluate()
            test()
        }
    }
}

internal const val SampleFileId: String = "00000000-0000-0000-0000-000000000000"

private val ThemeLibraries: List<String> =
    listOf(
        "org.jetbrains.compose.runtime:runtime",
        "org.jetbrains.compose.foundation:foundation",
        "org.jetbrains.compose.ui:ui",
    )

private val Material3: List<String> = listOf("org.jetbrains.compose.material3:material3")

private val Haze: List<String> = listOf("dev.chrisbanes.haze:haze", "dev.chrisbanes.haze:haze-blur")

internal val Project.tokensFile: File
    get() = projectDir.resolve("common/main/penpot/tokens.json")

internal val Project.componentsFile: File
    get() = projectDir.resolve("common/main/penpot/components.json")

internal inline fun <reified T : Task> Project.penpotTask(name: String): T =
    tasks.named<T>(name).get()

internal fun Project.componentsTask(): GeneratePenpotComponentsTask =
    tasks.named<GeneratePenpotComponentsTask>(GeneratePenpotComponentsTask.NAME).get()

private fun Project.dependencyNames(taskName: String): List<String> {
    val task: Task = tasks.named(taskName).get()
    return task.taskDependencies.getDependencies(task).map(Task::getName)
}

private fun Project.commonMainKotlinDirs(): Set<File> =
    extensions
        .getByType<KotlinMultiplatformExtension>()
        .sourceSets
        .getByName("commonMain")
        .kotlin
        .srcDirs

private fun Project.commonMainLibraries(): List<String> =
    configurations.getByName("commonMainImplementation").dependencies.map {
        "${it.group}:${it.name}"
    }
