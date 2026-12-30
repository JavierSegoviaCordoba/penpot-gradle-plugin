package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.internal.PenpotDesignSource
import com.javiersc.penpot.gradle.plugin.internal.PenpotGeneratedTests
import com.javiersc.penpot.gradle.plugin.internal.PenpotTestCode
import com.javiersc.penpot.gradle.plugin.internal.PenpotTestConfig
import com.javiersc.penpot.gradle.plugin.internal.PenpotTestKinds
import com.javiersc.penpot.gradle.plugin.internal.PenpotTestPicture
import com.javiersc.penpot.gradle.plugin.internal.PenpotTestTheme
import com.javiersc.penpot.gradle.plugin.internal.PenpotTestTokens
import com.javiersc.penpot.gradle.plugin.internal.PenpotThemes
import com.javiersc.penpot.gradle.plugin.internal.PenpotTokens
import java.io.File
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction

/**
 * Generates the program that draws the design with Compose for web, with the data that it has in
 * Penpot, and the list of the pictures that `penpotTest` compares. What has no test, as a component
 * with a fault, is in [report] and in a warning; with [strict] it fails.
 */
@CacheableTask
public abstract class PenpotGenerateTestsTask : DefaultTask(), PenpotDesignTask {

    init {
        group = PenpotGroup
        description = "Generates what draws the Penpot design in its tests"
    }

    @get:Input public abstract val testsComponents: Property<Boolean>

    @get:Input public abstract val testsAssets: Property<Boolean>

    @get:Input public abstract val testsScreens: Property<Boolean>

    @get:Input public abstract val testsTokens: Property<Boolean>

    /** The theme groups whose other themes are compared too, as `Mode`. */
    @get:Input public abstract val themes: ListProperty<String>

    /** The color token around the components, as `color.background`. */
    @get:Input @get:Optional public abstract val background: Property<String>

    /** The composable that the tests draw in, as `com.example.design.TestTheme`. */
    @get:Input public abstract val testTheme: Property<String>

    /** The scale of the pictures of the components and the assets. */
    @get:Input public abstract val scale: Property<Double>

    /** If a component without a test for a fault fails the build. */
    @get:Input public abstract val strict: Property<Boolean>

    /** The scales of the boards of the screens by width. */
    @get:Input public abstract val referenceScales: MapProperty<String, Double>

    @get:OutputDirectory public abstract val kotlinDirectory: DirectoryProperty

    /** The pictures of Penpot that the tests need, for `penpotSnapshots`. */
    @get:OutputFile public abstract val pictureList: RegularFileProperty

    /** The pictures that the tests compare with, and what has no test and why. */
    @get:OutputFile public abstract val report: RegularFileProperty

    @TaskAction
    public fun run(): Unit = failing {
        generate(
            source() ?: throw GradleException("There is no design: `penpotDownload` left no files")
        )
    }

    /** Generates the tests of [source]. */
    internal fun generate(source: PenpotDesignSource): Unit = failing {
        val components: JsonObject = source.components ?: JsonObject(emptyMap())
        val screens: JsonObject? = source.drawnScreens
        val designThemes = PenpotThemes(PenpotTokens.parse(source.tokens))
        val testThemes: List<PenpotTestTheme> =
            PenpotTestTheme.of(designThemes, themes.get(), background.orNull)
        val result: PenpotGeneratedTests =
            PenpotGeneratedTests.of(
                design = design(source.tokens, components, screens),
                components = components,
                screens = screens,
                photos = source.photos,
                kinds =
                    PenpotTestKinds(
                        components = testsComponents.get(),
                        assets = testsAssets.get(),
                        screens = testsScreens.get(),
                        tokens = testsTokens.get(),
                    ),
                screenScales = referenceScales.get(),
                drawingGroups = setOf(iconsGroup.get(), imagesGroup.get()),
                scale = scale.get(),
                code =
                    PenpotTestCode(
                        PenpotTestConfig(
                            packageName = packageName.get(),
                            theme = testTheme.get(),
                            themes = testThemes,
                            themeName = themeName.get(),
                        )
                    ),
                themes = testThemes,
                tokens = PenpotTestTokens(designThemes, background.orNull),
            )

        val directory: File = kotlinDirectory.get().asFile
        directory.deleteRecursively()
        result.files.forEach { (path, content) -> write(directory.resolve(path), content) }
        write(
            pictureList.get().asFile,
            JsonArray(result.pictures.map(PenpotTestPicture::json)).toString(),
        )
        val report: File = report.get().asFile
        write(
            report,
            buildString {
                appendLine("Pictures: ${result.pictures.size}")
                result.pictures.forEach { appendLine("  ${it.path}") }
                appendLine()
                appendLine("Without a test: ${result.missing.size}")
                result.missing.forEach { appendLine("  - $it") }
                appendLine()
                appendLine("Without the need of a test: ${result.skipped.size}")
                result.skipped.forEach { appendLine("  - $it") }
            },
        )
        if (result.missing.isEmpty()) return@failing
        val message: String =
            "Without a test: ${result.missing.size}. Report: $report\n" +
                result.missing.joinToString("\n") { "  - $it" }
        if (strict.get()) throw GradleException(message)
        logger.warn("w: Penpot: $message")
    }

    private fun write(file: File, text: String) {
        file.parentFile.mkdirs()
        file.writeText(text)
    }

    public companion object {
        public const val NAME: String = "penpotGenerateTests"
    }
}
