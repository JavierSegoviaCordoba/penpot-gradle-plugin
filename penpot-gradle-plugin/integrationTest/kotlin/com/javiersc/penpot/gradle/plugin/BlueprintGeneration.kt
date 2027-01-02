package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.project.test.extensions.GradleProjectTest
import com.javiersc.penpot.gradle.plugin.internal.PenpotDesignFolder
import com.javiersc.penpot.gradle.plugin.tasks.PenpotGenerateTask
import java.io.File
import org.gradle.api.Project
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/** The file of the screens of these tests. */
internal const val ScreensFileId: String = "11111111-2222-3333-4444-555555555555"

/**
 * The files that `penpotGenerate` writes of the Penpot [files], with [penpot] in its build and the
 * task as [generate] changes it.
 */
internal fun GradleProjectTest.blueprintGeneration(
    files: Map<String, String>,
    isStrict: Boolean = false,
    penpot: PenpotExtension.() -> Unit = {},
    generate: PenpotGenerateTask.() -> Unit = {},
): Map<String, String> {
    val generated: MutableMap<String, String> = sortedMapOf()
    blueprintProject(files, isStrict, penpot) { task ->
        task.generate()
        // A test has no build, which is what has the workers
        task.workPieces.unset()
        task.run()
        listOf(
                "kotlin" to task.kotlinDirectory,
                "resources" to task.resourcesDirectory,
                "reports" to task.reportDirectory,
            )
            .forEach { (name, directory) ->
                val root: File = directory.get().asFile
                root.walk().filter(File::isFile).forEach {
                    generated["$name/${it.relativeTo(root).invariantSeparatorsPath}"] =
                        it.readText()
                }
            }
    }
    return generated
}

private fun GradleProjectTest.blueprintProject(
    files: Map<String, String>,
    isStrict: Boolean,
    penpot: PenpotExtension.() -> Unit,
    test: Project.(PenpotGenerateTask) -> Unit,
) {
    gradleProjectTest(name = "sample-design") {
        group = "com.example"
        pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
        pluginManager.apply("org.jetbrains.compose")
        pluginManager.apply("com.javiersc.penpot")
        extensions.getByType<KotlinMultiplatformExtension>().jvm()
        extensions.getByType<PenpotExtension>().apply {
            fileId(SampleFileId)
            packageName("com.example.design")
            name("Sample")
            components { it.strict(false) }
            screens { screens ->
                screens.files(ScreensFileId)
                screens.strings {}
                screens.strict(isStrict)
            }
            penpot()
        }
        evaluate()
        val folder = PenpotDesignFolder(projectDir.resolve("build/penpot/design"))
        folder.write(
            files.keys.map { PenpotDesignFolder.Entry(id = it, name = it, file = "$it.json") }
        )
        files.forEach { (id, json) -> folder.jsonFile(id).writeText(json) }
        test(generateTask())
    }
}

/** The file of a design system with the tokens of the sample. */
internal fun String.withTokens(): String =
    replaceFirst("\"data\": {", "\"data\": {\"tokensLib\": ${UnderConstructionTokens},")
