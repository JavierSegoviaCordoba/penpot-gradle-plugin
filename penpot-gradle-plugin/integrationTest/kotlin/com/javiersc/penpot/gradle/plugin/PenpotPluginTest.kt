package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.project.test.extensions.GradleProjectTest
import com.javiersc.penpot.gradle.plugin.PenpotExtension.Visibility
import com.javiersc.penpot.gradle.plugin.tasks.PenpotAnalyzeTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotApplyTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotCheckTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotDownloadTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotGenerateTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotTagTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotUndoTask
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import java.io.File
import kotlin.test.Test
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.named
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

internal class PenpotPluginTest : GradleProjectTest() {

    @Test
    fun `penpot tasks and their wiring 1`() {
        penpotProject {
            // Only the ones that people run are in the list of tasks
            tasks
                .filter { "enpot" in it.name && it.group != null }
                .map(Task::getName)
                .shouldContainExactlyInAnyOrder(
                    PenpotDownloadTask.NAME,
                    PenpotGenerateTask.NAME,
                    PenpotCheckTask.NAME,
                    PenpotApplyTask.NAME,
                    PenpotUndoTask.NAME,
                    PenpotTagTask.NAME,
                )
            // What a task writes is what the next one reads, so there is no `dependsOn`
            dependencyNames("check").shouldContain(PenpotCheckTask.NAME)
            dependencyNames(PenpotCheckTask.NAME).shouldBe(listOf(PenpotAnalyzeTask.NAME))
            dependencyNames(PenpotAnalyzeTask.NAME).shouldBe(listOf(PenpotDownloadTask.NAME))
            dependencyNames(PenpotGenerateTask.NAME).shouldBe(listOf(PenpotDownloadTask.NAME))
            dependencyNames(PenpotApplyTask.NAME)
                .shouldContainExactlyInAnyOrder(PenpotAnalyzeTask.NAME, PenpotDownloadTask.NAME)
            // They write in Penpot only when they are asked to, never with a build
            dependencyNames("build").shouldNotContain(PenpotApplyTask.NAME)
            dependencyNames("build").shouldNotContain(PenpotTagTask.NAME)
            dependencyNames("check").shouldNotContain(PenpotApplyTask.NAME)
            commonMainKotlinDirs()
                .shouldContain(layout.buildDirectory.dir("generated/penpot/kotlin").get().asFile)
        }
    }

    @Test
    fun `penpot defaults 1`() {
        penpotProject {
            val download: PenpotDownloadTask = penpotTask(PenpotDownloadTask.NAME)
            download.server.get().shouldBe("https://design.penpot.app")
            download.fileIds.get().shouldBe(listOf(SampleFileId))
            download.version.isPresent.shouldBe(false)
            download.designDirectory
                .get()
                .asFile
                .shouldBe(projectDir.resolve("build/penpot/design"))

            val generate: PenpotGenerateTask = penpotTask(PenpotGenerateTask.NAME)
            generate.designDirectory.get().asFile.shouldBe(download.designDirectory.get().asFile)
            generate.fileId.get().shouldBe(SampleFileId)
            generate.packageName.get().shouldBe("com.example.sample.design")
            generate.themeName.get().shouldBe("SampleDesign")
            generate.tokenVisibility.get().shouldBe("private")
            generate.material3.get().shouldBe(false)
            generate.hasComponents.get().shouldBe(false)
            generate.screenFiles.get().shouldBe(emptyList())

            val tag: PenpotTagTask = penpotTask(PenpotTagTask.NAME)
            tag.version.get().shouldBe(version.toString())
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
                version("1.4.0")
                tokenVisibility(Visibility.Internal)
                material3 { material3 ->
                    material3.color("color.danger", slot = "error")
                    material3.typography("type.heading", slot = "headlineMedium")
                    material3.shape("radius.full", slot = "extraLarge")
                }
            }
        ) {
            val download: PenpotDownloadTask = penpotTask(PenpotDownloadTask.NAME)
            download.server.get().shouldBe("https://penpot.example.com")
            download.version.get().shouldBe("1.4.0")
            penpotTask<PenpotApplyTask>(PenpotApplyTask.NAME).version.get().shouldBe("1.4.0")

            val generate: PenpotGenerateTask = penpotTask(PenpotGenerateTask.NAME)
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
    fun `allowing missing screens is an input of the generation and of the check alike 1`() {
        penpotProject {
            penpotTask<PenpotGenerateTask>(PenpotGenerateTask.NAME)
                .allowsMissing
                .get()
                .shouldBe(false)
            penpotTask<PenpotAnalyzeTask>(PenpotAnalyzeTask.NAME)
                .allowsMissing
                .get()
                .shouldBe(false)
        }
        penpotProject(penpot = { screens { it.allowsMissing() } }) {
            penpotTask<PenpotGenerateTask>(PenpotGenerateTask.NAME)
                .allowsMissing
                .get()
                .shouldBe(true)
            penpotTask<PenpotAnalyzeTask>(PenpotAnalyzeTask.NAME).allowsMissing.get().shouldBe(true)
        }
    }

    @Test
    fun `the files with screens are downloaded too, and only they are the ones of the screens 1`() {
        penpotProject(penpot = { screens { it.files("screens-a", "screens-b") } }) {
            penpotTask<PenpotDownloadTask>(PenpotDownloadTask.NAME)
                .fileIds
                .get()
                .shouldBe(listOf(SampleFileId, "screens-a", "screens-b"))
            penpotTask<PenpotGenerateTask>(PenpotGenerateTask.NAME)
                .screenFiles
                .get()
                .shouldBe(listOf(PenpotScreenFile("screens-a"), PenpotScreenFile("screens-b")))
        }
        penpotProject(
            penpot = {
                screens {
                    it.files("screens")
                    it.files("shop") { shop ->
                        shop.wide("web")
                        shop.narrow("mobile")
                        shop.files("both")
                    }
                }
            }
        ) {
            penpotTask<PenpotGenerateTask>(PenpotGenerateTask.NAME)
                .screenFiles
                .get()
                .shouldBe(
                    listOf(
                        PenpotScreenFile("screens"),
                        PenpotScreenFile("web", app = "shop", width = "wide"),
                        PenpotScreenFile("mobile", app = "shop", width = "narrow"),
                        PenpotScreenFile("both", app = "shop"),
                    )
                )
        }
    }

    @Test
    fun `penpot components options go to the generation and the strict ones to a release 1`() {
        penpotProject(
            penpot = {
                components { components ->
                    components.include("Inputs / tag")
                    components.exclude("Cards / draft")
                    components.iconsGroup("Pictograms")
                    components.customMarks("heatmap")
                    components.strict()
                }
            }
        ) {
            val generate: PenpotGenerateTask = penpotTask(PenpotGenerateTask.NAME)
            generate.hasComponents.get().shouldBe(true)
            generate.includes.get().shouldBe(listOf("Inputs / tag"))
            generate.excludes.get().shouldBe(listOf("Cards / draft"))
            generate.iconsGroup.get().shouldBe("Pictograms")
            generate.imagesGroup.get().shouldBe("Images")
            generate.customMarks.get().shouldBe(listOf("heatmap"))
            generate.strictComponents.get().shouldBe(true)
            generate.strictScreens.get().shouldBe(false)
        }
    }

    @Test
    fun `a build that the users take refuses the design with faults 1`() {
        fun isStrict(vararg names: String): List<Boolean> {
            val strict: MutableList<Boolean> = mutableListOf()
            gradleProjectTest(name = "sample-design") {
                group = "com.example"
                gradle.startParameter.setTaskNames(names.toList())
                pluginManager.apply("org.jetbrains.kotlin.multiplatform")
                pluginManager.apply("com.javiersc.penpot")
                extensions.getByType<KotlinMultiplatformExtension>().jvm()
                extensions.getByType<PenpotExtension>().fileId(SampleFileId)
                evaluate()
                val generate: PenpotGenerateTask = penpotTask(PenpotGenerateTask.NAME)
                strict += generate.strictScreens.get()
                strict += generate.strictComponents.get()
            }
            return strict
        }
        isStrict(":app:assembleRelease").shouldBe(listOf(true, true))
        isStrict("clean", "publish").shouldBe(listOf(true, true))
        isStrict("assembleDebug").shouldBe(listOf(false, false))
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
            // With components always MaterialKolor, Calendar and datetime come
            commonMainLibraries()
                .shouldBe(ThemeLibraries + Material3 + Haze + MaterialKolor + Calendar + Datetime)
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

private val MaterialKolor: List<String> = listOf("com.materialkolor:material-kolor-palette")

private val Calendar: List<String> = listOf("com.kizitonwose.calendar:compose-multiplatform")

private val Datetime: List<String> = listOf("org.jetbrains.kotlinx:kotlinx-datetime")

internal inline fun <reified T : Task> Project.penpotTask(name: String): T =
    tasks.named<T>(name).get()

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
