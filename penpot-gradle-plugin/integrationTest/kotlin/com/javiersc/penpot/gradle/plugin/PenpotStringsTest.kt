package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.project.test.extensions.GradleProjectTest
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponents
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreensExtractor
import com.javiersc.penpot.gradle.plugin.internal.MergePenpotResources
import com.javiersc.penpot.gradle.plugin.tasks.PenpotGenerateTask
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.file.shouldExist
import io.kotest.matchers.file.shouldNotExist
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import kotlin.test.Test
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.tasks.Sync
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.named
import org.jetbrains.compose.ComposeExtension
import org.jetbrains.compose.resources.ResourcesExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/** The fixed texts of the screens of [UnderConstructionFiles] as strings of the resources. */
internal class PenpotStringsTest : GradleProjectTest() {

    @Test
    fun `the strings are only generated when they are enabled 1`() {
        stringsProject(strings = null) { generate ->
            generate.hasStrings.get().shouldBe(false)
            generate.generateFiles()
            generate.resourcesDirectory.get().asFile.resolve("values").shouldNotExist()
        }
        stringsProject { generate ->
            generate.hasStrings.get().shouldBe(true)
            generate.stringsFileName.get().shouldBe("strings.xml")
        }
    }

    @Test
    fun `the screens read the class of the resources of Compose 1`() {
        stringsProject { generate ->
            generate.resourcesPackage
                .get()
                .shouldBe("com.example.sample_design.generated.resources")
            generate.resourcesClass.get().shouldBe("Res")
            resourcesExtension.generateResClass.shouldBe(
                ResourcesExtension.ResourceClassGeneration.Always
            )
            generate.generateFiles()
            generate.generated("TripsScreen").run {
                shouldContain("import com.example.sample_design.generated.resources.Res\n")
                shouldContain("penpotString(Res.string.notice_message)")
            }
            generate.resourcesDirectory.get().asFile.resolve("values/strings.xml").readText().run {
                shouldContain("<string name=\"under_construction\">Under construction</string>")
                shouldContain(
                    "<string name=\"notice_message\">This screen will be ready soon.</string>"
                )
            }
            generate.screensReport().shouldContain("\nStrings: ")
        }
        stringsProject(
            beforeEvaluate = {
                resourcesExtension.packageOfResClass = "com.example.texts"
                resourcesExtension.nameOfResClass = "Texts"
            }
        ) { generate ->
            generate.generateFiles()
            generate.generated("TripsScreen").run {
                shouldContain("import com.example.texts.Texts\n")
                shouldContain("penpotString(Texts.string.notice_message)")
            }
        }
    }

    @Test
    fun `the strings need the plugin of Compose 1`() {
        stringsProject(hasCompose = false) { generate ->
            shouldThrow<GradleException> { generate.generateFiles() }
                .message
                .orEmpty()
                .shouldContain("org.jetbrains.compose")
        }
    }

    @Test
    fun `the strings of the design are a resource of their own with the name of the project 1`() {
        stringsProject(strings = { fileName("penpot_strings.xml") }) { generate ->
            generate.generateFiles()
            generate.resourcesDirectory
                .get()
                .asFile
                .resolve("values/penpot_strings.xml")
                .shouldExist()
            generate.resourcesDirectory.get().asFile.resolve("values/strings.xml").shouldNotExist()
        }
    }

    @Test
    fun `the resources of the project and the generated ones go to Compose together, without overwriting 1`() {
        stringsProject { generate ->
            val merge: Sync = tasks.named<Sync>(MergePenpotResources).get()
            merge.duplicatesStrategy.shouldBe(DuplicatesStrategy.FAIL)
            merge.destinationDir.shouldBe(projectDir.resolve("build/generated/penpotResources"))
            // The merge reads the generation, so it runs after it without a `dependsOn`
            merge.taskDependencies.getDependencies(merge).shouldContain(generate)
        }
    }

    private fun stringsProject(
        hasCompose: Boolean = true,
        strings: (PenpotExtension.Strings.() -> Unit)? = {},
        beforeEvaluate: Project.() -> Unit = {},
        test: Project.(PenpotGenerateTask) -> Unit,
    ) {
        gradleProjectTest(name = "sample-design") {
            group = "com.example"
            pluginManager.apply("org.jetbrains.kotlin.multiplatform")
            if (hasCompose) {
                pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
                pluginManager.apply("org.jetbrains.compose")
            }
            pluginManager.apply("com.javiersc.penpot")
            extensions.getByType<KotlinMultiplatformExtension>().jvm()
            extensions.getByType<PenpotExtension>().apply {
                fileId(SampleFileId)
                packageName("com.example.design")
                name("Sample")
                screens { screens -> strings?.let { screens.strings { it.strings() } } }
            }
            beforeEvaluate()
            evaluate()
            val library: String = UnderConstructionFiles.library()
            tokensFile.writeText(UnderConstructionFiles.tokens)
            componentsFile.writeText(PenpotComponents.extract(library))
            screensFile.writeText(
                PenpotScreensExtractor.extract(
                    screenFiles =
                        listOf(PenpotScreensExtractor.Source(UnderConstructionFiles.screens())),
                    libraryFile = library,
                    image = { id -> id.encodeToByteArray() },
                )
            )
            test(generateTask())
        }
    }

    private val Project.resourcesExtension: ResourcesExtension
        get() = extensions.getByType<ComposeExtension>().extensions.getByType<ResourcesExtension>()
}
