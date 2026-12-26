package com.javiersc.penpot.gradle.plugin

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentFiles
import com.javiersc.penpot.gradle.plugin.internal.PenpotDesignSource
import com.javiersc.penpot.gradle.plugin.tasks.PenpotGenerateTask
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.gradle.api.Project

/**
 * The tokens, the components or the screens of a project in one JSON, as the tests read and change
 * them. They are what `penpotGenerate` reads of the design, once it has extracted them from the
 * Penpot files, so the tests don't need Penpot files.
 */
internal class DesignFile(private val whole: File) {

    fun exists(): Boolean = whole.exists()

    fun readText(): String = whole.readText()

    fun writeText(text: String) {
        whole.parentFile.mkdirs()
        whole.writeText(text)
    }

    /** Writes the JSON of the resource [name]. */
    fun writeFixture(name: String) {
        writeText(checkNotNull(DesignFile::class.java.getResource("/penpot/$name")).readText())
    }
}

internal val Project.tokensFile: DesignFile
    get() = DesignFile(projectDir.resolve("build/design/tokens.json"))

internal val Project.componentsFile: DesignFile
    get() = DesignFile(projectDir.resolve("build/design/components.json"))

internal val Project.screensFile: DesignFile
    get() = DesignFile(projectDir.resolve("build/design/screens.json"))

/** The design of the files of the project, as the generation reads it. */
internal fun Project.designSource(): PenpotDesignSource {
    fun json(file: DesignFile): JsonObject? =
        if (file.exists()) Json.parseToJsonElement(file.readText()) as JsonObject else null

    fun mains(json: JsonObject?, key: String): JsonObject =
        json?.get(key) as? JsonObject ?: JsonObject(emptyMap())

    val components: JsonObject? = json(componentsFile)
    val screens: JsonObject? = json(screensFile)
    // The fixtures of the screens have the mains that their copies are of
    val copies =
        JsonObject(mains(screens, "components") + mains(components, PenpotComponentFiles.Copies))
    return PenpotDesignSource(
        tokens = tokensFile.readText(),
        components =
            components?.let { JsonObject(it + (PenpotComponentFiles.Copies to copies)).toString() },
        screens = screens?.toString(),
    )
}

/** The task that generates the code of the design. */
internal fun Project.generateTask(): PenpotGenerateTask =
    tasks.named(PenpotGenerateTask.NAME, PenpotGenerateTask::class.java).get()

/** Generates the code of the files of the project. */
internal fun PenpotGenerateTask.generateFiles() {
    generate(project.designSource())
}

/** The names of the files of the generated code, without the one of the theme. */
internal fun PenpotGenerateTask.generatedFiles(): List<String> =
    kotlinDirectory
        .get()
        .asFile
        .walk()
        .filter(File::isFile)
        .map(File::getName)
        .filter { it != "SampleTheme.kt" }
        .sorted()
        .toList()

internal fun PenpotGenerateTask.generated(name: String): String =
    kotlinDirectory.get().asFile.resolve("com/example/design/$name.kt").readText()

/** The report of the components. */
internal fun PenpotGenerateTask.report(): String =
    reportDirectory.get().asFile.resolve("components.txt").readText()

/** The report of the screens. */
internal fun PenpotGenerateTask.screensReport(): String =
    reportDirectory.get().asFile.resolve("screens.txt").readText()

/** The file with the report of the components. */
internal val PenpotGenerateTask.componentsReportFile: File
    get() = reportDirectory.get().asFile.resolve("components.txt")

/** The file with the report of the screens. */
internal val PenpotGenerateTask.screensReportFile: File
    get() = reportDirectory.get().asFile.resolve("screens.txt")
