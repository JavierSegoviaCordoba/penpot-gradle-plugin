package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.project.test.extensions.GradleProjectTest
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponents
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreensExtractor
import com.javiersc.penpot.gradle.plugin.tasks.PenpotGenerateTask
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.string.shouldContain
import java.io.File
import org.gradle.api.Project
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/** The layers of a row of three texts that doesn't fit in 200. */
internal fun texts(): String =
    listOf("all", "food", "home").joinToString(prefix = "\"children\": [", postfix = "]") {
        """{"name": "$it", "type": "text", "text": "$it", "width": 80, "height": 16,
            "growType": "auto-width"}"""
    }

/** The screens under construction, whose overlay is a panel. */
internal val panelScreens: String =
    UnderConstructionFiles.screens()
        .replace("Share (dialog)", "Share (panel)")
        .replace("Share (sheet)", "Share (panel)")
        .replace(
            "\"name\": \"Share (panel) [wide] @under-construction @entry\",",
            "\"name\": \"Share (panel) [wide] @under-construction @entry @title: Compartir\", " +
                "\"appliedTokens\": {\"width\": \"size.panel\"},",
        )

/** The screens under construction, with [marks] after the names of these boards. */
internal fun titledScreens(vararg marks: Pair<String, String>): String =
    marks.fold(UnderConstructionFiles.screens()) { screens, (board, mark) ->
        val name = "\"name\": \"$board"
        screens.shouldContain(name)
        screens.replace(name, "$name $mark")
    }

/** A project with the files of [UnderConstructionFiles], as the update tasks leave them. */
internal fun GradleProjectTest.underConstructionProject(
    library: String = UnderConstructionFiles.library(),
    screens: String = UnderConstructionFiles.screens(),
    sources: List<PenpotScreensExtractor.Source> = listOf(PenpotScreensExtractor.Source(screens)),
    strict: Boolean = false,
    test: Project.(PenpotGenerateTask) -> Unit,
) {
    screensProject(screens = { if (strict) strict() }) { generate ->
        tokensFile.writeText(UnderConstructionFiles.tokens)
        componentsFile.writeText(PenpotComponents.extract(library))
        screensFile.writeText(
            PenpotScreensExtractor.extract(
                screenFiles = sources,
                libraryFile = library,
                image = { id -> id.encodeToByteArray() },
            )
        )
        test(generate)
    }
}

internal fun GradleProjectTest.screensProject(
    fixture: String = "basic",
    components: String = "components",
    screens: PenpotExtension.Screens.() -> Unit = {},
    penpot: PenpotExtension.() -> Unit = {},
    beforeEvaluate: Project.() -> Unit = {},
    test: Project.(PenpotGenerateTask) -> Unit,
) {
    gradleProjectTest(name = "sample-design") {
        group = "com.example"
        pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        pluginManager.apply("com.javiersc.penpot")
        extensions.getByType<KotlinMultiplatformExtension>().jvm()
        extensions.getByType<PenpotExtension>().apply {
            fileId(SampleFileId)
            packageName("com.example.design")
            name("Sample")
            components { it.strict(false) }
            screens {
                it.strict(false)
                it.screens()
            }
            penpot()
        }
        beforeEvaluate()
        evaluate()
        tokensFile.writeFixture("screens/tokens.json")
        componentsFile.writeFixture("screens/$components.json")
        screensFile.writeFixture("screens/$fixture.json")
        test(generateTask())
    }
}

/** The code of the samples of the screens, which is in a file for each one and the common one. */
internal fun PenpotGenerateTask.samples(): String =
    kotlinDirectory
        .get()
        .asFile
        .resolve("com/example/design")
        .listFiles()
        .orEmpty()
        .filter { it.name.endsWith("Sample.kt") || it.name == "PenpotScreenSamples.kt" }
        .joinToString("\n") { it.readText() }

/** The folders of `commonMain`, with the ones of what a task generates. */
internal fun Project.commonMainKotlinDirs(): Set<File> =
    extensions.getByType<KotlinMultiplatformExtension>().sourceSets.getByName("commonMain").run {
        kotlin.srcDirs + generatedKotlin.srcDirs
    }
