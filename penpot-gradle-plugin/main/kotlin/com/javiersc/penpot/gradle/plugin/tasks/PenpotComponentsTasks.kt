package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentGenerator
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponents
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentsConfig
import com.javiersc.penpot.gradle.plugin.internal.PenpotGeneratedComponents
import com.javiersc.penpot.gradle.plugin.internal.PenpotGenerationException
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotThemeSelection
import com.javiersc.penpot.gradle.plugin.internal.PenpotTokens
import com.javiersc.penpot.gradle.plugin.internal.strictError
import com.javiersc.penpot.gradle.plugin.internal.textReport
import java.io.File
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Task
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.plugins.BasePlugin
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.language.base.plugins.LifecycleBasePlugin
import org.gradle.work.DisableCachingByDefault

/** A task that tells the icons and the images from the other components by their Penpot group. */
public interface PenpotDrawingsTask : Task {

    /** The Penpot group of the icons, `Icons` by default. */
    @get:Input public val iconsGroup: Property<String>

    /** The Penpot group of the images, `Images` by default. */
    @get:Input public val imagesGroup: Property<String>
}

/**
 * A task that knows the theme of Material 3, where the components with the mark `@material` are the
 * official ones.
 */
public interface PenpotMaterial3ThemeTask : Task {

    /** The Penpot theme group of the theme, as `Style`; without it, no theme has them. */
    @get:Input @get:Optional public val material3ThemeGroup: Property<String>

    /** The theme, as `Material`. */
    @get:Input @get:Optional public val material3Theme: Property<String>
}

internal fun PenpotMaterial3ThemeTask.themeSelection(): PenpotThemeSelection? {
    val group: String = material3ThemeGroup.orNull ?: return null
    val theme: String = material3Theme.orNull ?: return null
    return PenpotThemeSelection(group = group, theme = theme)
}

private fun PenpotDrawingsTask.extract(fileJson: String): String =
    PenpotComponents.extract(
        fileJson = fileJson,
        iconsGroup = iconsGroup.get(),
        imagesGroup = imagesGroup.get(),
    )

/**
 * Downloads the Penpot file and keeps its components in the committed components file: only what
 * the generator reads, with sorted keys, so a diff only shows what changed.
 */
@DisableCachingByDefault(because = "It downloads the current components from Penpot")
public abstract class UpdatePenpotComponentsTask :
    DefaultTask(), PenpotFileTask, PenpotDrawingsTask {

    init {
        group = PenpotGroup
        description = "Downloads the Penpot components into the committed components file"
        outputs.upToDateWhen { false }
    }

    @get:OutputFile public abstract val componentsFile: RegularFileProperty

    @TaskAction
    public fun run() {
        val components: String = extract(client().file(fileId.get()))
        componentsFile.get().asFile.apply {
            parentFile.mkdirs()
            writeText(components)
        }
    }

    public companion object {
        public const val NAME: String = "updatePenpotComponents"
    }
}

/**
 * Fails if the Penpot components differ from the committed components file. The ETag of the Penpot
 * file is an input, so it comes from the build cache while the file doesn't change.
 */
@CacheableTask
public abstract class CheckPenpotComponentsTask :
    DefaultTask(), PenpotFileTask, PenpotDrawingsTask {

    init {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        description = "Checks that the committed components file has the current Penpot components"
        outputs.cacheIf("the Penpot file ETag is known") { etag.isPresent }
    }

    @get:Inject protected abstract val objects: ObjectFactory

    @get:Input @get:Optional public abstract val etag: Property<String>

    @get:Internal public abstract val componentsFile: RegularFileProperty

    /** The components file, which can be missing before the first `updatePenpotComponents`. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public val componentsFileInput: ConfigurableFileCollection =
        objects.fileCollection().from(componentsFile)

    @get:OutputFile public abstract val result: RegularFileProperty

    @TaskAction
    public fun run() {
        val file: File = componentsFile.get().asFile
        val update = "Run `./gradlew ${UpdatePenpotComponentsTask.NAME}` and commit $file"
        if (!file.exists()) throw GradleException("There is no Penpot components file. $update")
        val remote: String = extract(client().file(fileId.get()))
        if (remote != file.readText()) {
            throw GradleException("The Penpot components changed. $update")
        }
        result.get().asFile.apply {
            parentFile.mkdirs()
            writeText(etag.orNull.orEmpty())
        }
    }

    public companion object {
        public const val NAME: String = "checkPenpotComponents"
    }
}

/**
 * Generates a composable per Penpot component, and the icons and the images of the theme, from the
 * committed components and tokens files, into the build directory. A component that breaks a rule
 * is not generated, and it is reported with a warning and in [report], with the violations grouped
 * by rule. With [strict], the build also fails for it, after writing the report, with every
 * violation.
 */
@CacheableTask
public abstract class GeneratePenpotComponentsTask :
    DefaultTask(), PenpotDrawingsTask, PenpotMaterial3ThemeTask {

    init {
        group = BasePlugin.BUILD_GROUP
        description = "Generates the Compose components of the Penpot components"
    }

    @get:Inject protected abstract val objects: ObjectFactory

    @get:Internal public abstract val componentsFile: RegularFileProperty

    @get:Internal public abstract val tokensFile: RegularFileProperty

    /** The components and tokens files, which can be missing before the first update. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public val inputFiles: ConfigurableFileCollection =
        objects.fileCollection().from(componentsFile, tokensFile)

    @get:Input public abstract val packageName: Property<String>

    @get:Input public abstract val themeName: Property<String>

    /** The Penpot names or groups of the components to generate; all of them if it is empty. */
    @get:Input public abstract val includes: ListProperty<String>

    /** The Penpot names or groups of the components not to generate nor report. */
    @get:Input public abstract val excludes: ListProperty<String>

    /** The marks that the project declares, as `heatmap` for `@heatmap`. */
    @get:Input public abstract val customMarks: ListProperty<String>

    /** If a component that breaks a rule fails the build. */
    @get:Input public abstract val strict: Property<Boolean>

    @get:OutputDirectory public abstract val outputDir: DirectoryProperty

    /** The generated components and the ones that break a rule, with why. */
    @get:OutputFile public abstract val report: RegularFileProperty

    @TaskAction
    public fun run() {
        val components: File = componentsFile.get().asFile
        val tokens: File = tokensFile.get().asFile
        listOf(
                components to UpdatePenpotComponentsTask.NAME,
                tokens to UpdatePenpotTokensTask.NAME,
            )
            .filterNot { it.first.exists() }
            .forEach { (file, task) ->
                throw GradleException(
                    "There is no Penpot file $file. Run `./gradlew $task` and commit it"
                )
            }
        val json: String = components.readText()
        val result: PenpotGeneratedComponents =
            try {
                val customMarks: Set<String> = PenpotMarks.customMarks(customMarks.get())
                PenpotComponentGenerator(
                        components = PenpotComponents.parse(json, customMarks),
                        tokens = PenpotTokens.parse(tokens.readText()),
                        config =
                            PenpotComponentsConfig(
                                packageName = packageName.get(),
                                themeName = themeName.get(),
                                includes = includes.get(),
                                excludes = excludes.get(),
                                iconsGroup = iconsGroup.get(),
                                imagesGroup = imagesGroup.get(),
                                material3Theme = themeSelection(),
                            ),
                        drawings = PenpotComponents.parseDrawings(json, customMarks),
                    )
                    .generate()
            } catch (exception: PenpotGenerationException) {
                throw GradleException(exception.message.orEmpty(), exception)
            }

        result.warnings.forEach { warning -> logger.warn("w: Penpot: $warning") }
        val fails: Boolean = strict.get() && result.violations.isNotEmpty()
        if (!fails) {
            val byComponent: Map<String, List<PenpotComponentViolation>> =
                result.violations.groupBy { it.component }
            byComponent.forEach { (component, violations) ->
                logger.warn(
                    "w: The Penpot component `$component` is not generated:\n" +
                        violations.joinToString("\n") { "  - ${it.message}" }
                )
            }
        }

        val outputDir: File = outputDir.get().asFile
        outputDir.deleteRecursively()
        val packageDir: File = outputDir.resolve(packageName.get().replace(".", "/"))
        packageDir.mkdirs()
        result.files.forEach { file -> packageDir.resolve(file.fileName).writeText(file.content) }

        val report: File = report.get().asFile
        report.parentFile.mkdirs()
        report.writeText(result.textReport())

        if (fails) {
            throw GradleException(
                result.strictError(
                    reportPath = report.path,
                    updateTask = UpdatePenpotComponentsTask.NAME,
                )
            )
        }
    }

    public companion object {
        public const val NAME: String = "generatePenpotComponents"
    }
}
