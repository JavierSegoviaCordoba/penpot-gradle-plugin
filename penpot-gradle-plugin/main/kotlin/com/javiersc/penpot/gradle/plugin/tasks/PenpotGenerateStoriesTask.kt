package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.internal.PenpotDesignSource
import com.javiersc.penpot.gradle.plugin.internal.PenpotGeneratedTests
import com.javiersc.penpot.gradle.plugin.internal.PenpotStories
import com.javiersc.penpot.gradle.plugin.internal.PenpotTestCode
import com.javiersc.penpot.gradle.plugin.internal.PenpotTestConfig
import com.javiersc.penpot.gradle.plugin.internal.PenpotTestKinds
import com.javiersc.penpot.gradle.plugin.internal.PenpotTestTheme
import com.javiersc.penpot.gradle.plugin.internal.PenpotTestTokens
import com.javiersc.penpot.gradle.plugin.internal.PenpotThemes
import com.javiersc.penpot.gradle.plugin.internal.PenpotTokens
import com.javiersc.penpot.gradle.plugin.internal.rules.BreakpointTokenRule
import java.io.File
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

/**
 * Generates the stories of the design for the gallery of Storytale: its components, icons, images
 * and tokens, drawn with the data that they have in Penpot.
 */
@CacheableTask
public abstract class PenpotGenerateStoriesTask : DefaultTask(), PenpotDesignTask {

    init {
        group = PenpotGroup
        description = "Generates the gallery of the Penpot design for Storytale"
    }

    /** The composable that the stories draw in, as `com.example.design.SampleTheme`. */
    @get:Input public abstract val storyTheme: Property<String>

    /** The color token of the background of the theme, which the samples of the tokens need. */
    @get:Input @get:Optional public abstract val background: Property<String>

    @get:OutputDirectory public abstract val kotlinDirectory: DirectoryProperty

    @TaskAction
    public fun run(): Unit = failing {
        generate(
            source() ?: throw GradleException("There is no design: `penpotDownload` left no files")
        )
    }

    /** Generates the stories of [source]. */
    internal fun generate(source: PenpotDesignSource): Unit = failing {
        val components: String = source.components.orEmpty()
        val designThemes = PenpotThemes(PenpotTokens.parse(source.tokens))
        val tokensBackground: String? = background.orNull
        if (tokensBackground == null) {
            logger.warn(
                "w: the gallery has no stories of the tokens: set the color token of the " +
                    "background of the theme, as `testing { background(\"color.background\") }`"
            )
        }
        val themes: List<PenpotTestTheme> =
            PenpotTestTheme.of(designThemes, emptyList(), background = null)
        val tests: PenpotGeneratedTests =
            PenpotGeneratedTests.of(
                design = design(source.tokens, components, screens = null),
                components = components,
                screens = null,
                photos = source.photos,
                kinds =
                    PenpotTestKinds(
                        components = true,
                        assets = true,
                        screens = false,
                        tokens = tokensBackground != null,
                    ),
                screenScales = emptyMap(),
                drawingGroups = setOf(iconsGroup.get(), imagesGroup.get()),
                scale = 1.0,
                code =
                    PenpotTestCode(
                        PenpotTestConfig(
                            packageName = packageName.get(),
                            theme = storyTheme.get(),
                            themes = themes,
                            themeName = themeName.get(),
                        )
                    ),
                themes = themes,
                tokens = PenpotTestTokens(designThemes, tokensBackground),
            )

        if (tests.missing.isNotEmpty()) {
            logger.warn(
                "w: Penpot: without a story: ${tests.missing.size}\n" +
                    tests.missing.joinToString("\n") { "  - $it" } +
                    breakpointHint(source.tokens)
            )
        }

        val directory: File = kotlinDirectory.get().asFile
        directory.deleteRecursively()
        PenpotStories.files(tests, packageName.get(), storyTheme.get()).forEach { (path, content) ->
            val file: File = directory.resolve(path)
            file.parentFile.mkdirs()
            file.writeText(content)
        }
    }

    /** A sample is a board for a wide window, which the generation tells by its token. */
    private fun breakpointHint(tokens: String): String =
        if (BreakpointTokenRule.Token in PenpotThemes(PenpotTokens.parse(tokens)).tokensOfType("sizing")) ""
        else "\nAdd the token `${BreakpointTokenRule.Token}` to the design: there is no story without it"

    public companion object {
        public const val NAME: String = "penpotGenerateStories"
    }
}
