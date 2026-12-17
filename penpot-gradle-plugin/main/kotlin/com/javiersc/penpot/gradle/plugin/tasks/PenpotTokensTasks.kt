package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.internal.PenpotClient
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponents
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentsConfig
import com.javiersc.penpot.gradle.plugin.internal.PenpotComposeGenerator
import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawingGenerator
import com.javiersc.penpot.gradle.plugin.internal.PenpotGeneratedCode
import com.javiersc.penpot.gradle.plugin.internal.PenpotGeneratedDrawings
import com.javiersc.penpot.gradle.plugin.internal.PenpotGenerationException
import com.javiersc.penpot.gradle.plugin.internal.PenpotGeneratorConfig
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotMaterial3Config
import com.javiersc.penpot.gradle.plugin.internal.PenpotTokens
import java.io.File
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.plugins.BasePlugin
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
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

internal const val PenpotGroup: String = "penpot"

/** The Penpot file a task talks to, and the access token, which is never a task input. */
public interface PenpotFileTask {

    @get:Input public val server: Property<String>

    @get:Input public val fileId: Property<String>

    @get:Internal public val token: Property<String>
}

internal fun PenpotFileTask.client(): PenpotClient {
    val token: String =
        token.orNull
            ?: throw GradleException(
                "Set the PENPOT_ACCESS_TOKEN environment variable or Gradle property with a " +
                    "Penpot access token (Penpot → Your account → Access tokens)"
            )
    return PenpotClient(server = server.get(), token = token)
}

/**
 * Downloads the Penpot tokens into the committed tokens file, with sorted keys so a diff only shows
 * what changed.
 */
@DisableCachingByDefault(because = "It downloads the current tokens from Penpot")
public abstract class UpdatePenpotTokensTask : DefaultTask(), PenpotFileTask {

    init {
        group = PenpotGroup
        description = "Downloads the Penpot tokens into the committed tokens file"
        outputs.upToDateWhen { false }
    }

    @get:OutputFile public abstract val tokensFile: RegularFileProperty

    @TaskAction
    public fun run() {
        val tokens: String = PenpotTokens.normalize(client().fileTokens(fileId.get()))
        tokensFile.get().asFile.apply {
            parentFile.mkdirs()
            writeText(tokens)
        }
    }

    public companion object {
        public const val NAME: String = "updatePenpotTokens"
    }
}

/**
 * Fails if the Penpot tokens differ from the committed tokens file. The ETag of the Penpot file is
 * an input, so it comes from the build cache while neither the file nor the tokens change.
 */
@CacheableTask
public abstract class CheckPenpotTokensTask : DefaultTask(), PenpotFileTask {

    init {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        description = "Checks that the committed tokens file has the current Penpot tokens"
        outputs.cacheIf("the Penpot file ETag is known") { etag.isPresent }
    }

    @get:Inject protected abstract val objects: ObjectFactory

    @get:Input @get:Optional public abstract val etag: Property<String>

    @get:Internal public abstract val tokensFile: RegularFileProperty

    /** The tokens file, which can be missing before the first `updatePenpotTokens`. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public val tokensFileInput: ConfigurableFileCollection =
        objects.fileCollection().from(tokensFile)

    @get:OutputFile public abstract val result: RegularFileProperty

    @TaskAction
    public fun run() {
        val file: File = tokensFile.get().asFile
        val update = "Run `./gradlew ${UpdatePenpotTokensTask.NAME}` and commit $file"
        if (!file.exists()) throw GradleException("There is no Penpot tokens file. $update")
        val remote: String = PenpotTokens.normalize(client().fileTokens(fileId.get()))
        if (remote != file.readText()) {
            throw GradleException("The Penpot tokens changed. $update")
        }
        result.get().asFile.apply {
            parentFile.mkdirs()
            writeText(etag.orNull.orEmpty())
        }
    }

    public companion object {
        public const val NAME: String = "checkPenpotTokens"
    }
}

/** Generates the Compose theme from the committed tokens file, into the build directory. */
@CacheableTask
public abstract class GeneratePenpotTokensTask : DefaultTask(), PenpotMaterial3ThemeTask {

    init {
        group = BasePlugin.BUILD_GROUP
        description = "Generates the Compose theme of the Penpot tokens"
    }

    @get:Inject protected abstract val objects: ObjectFactory

    @get:Internal public abstract val tokensFile: RegularFileProperty

    /** The tokens file, which can be missing before the first `updatePenpotTokens`. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public val tokensFileInput: ConfigurableFileCollection =
        objects.fileCollection().from(tokensFile)

    /**
     * The components file, whose icons and images the theme reads, as `SampleTheme.icon`; missing
     * without components.
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public abstract val componentsFile: ConfigurableFileCollection

    /** The Penpot names or groups of the components to generate; all of them if it is empty. */
    @get:Input public abstract val componentsIncludes: ListProperty<String>

    /** The Penpot names or groups of the components not to generate nor report. */
    @get:Input public abstract val componentsExcludes: ListProperty<String>

    /** The marks that the project declares, as `heatmap` for `@heatmap`. */
    @get:Input public abstract val customMarks: ListProperty<String>

    @get:Input public abstract val packageName: Property<String>

    @get:Input public abstract val themeName: Property<String>

    @get:Input public abstract val tokenVisibility: Property<String>

    @get:Input public abstract val material3: Property<Boolean>

    @get:Input public abstract val material3Colors: MapProperty<String, String>

    @get:Input public abstract val material3Typography: MapProperty<String, String>

    @get:Input public abstract val material3Shapes: MapProperty<String, String>

    @get:OutputDirectory public abstract val outputDir: DirectoryProperty

    @TaskAction
    public fun run() {
        val file: File = tokensFile.get().asFile
        if (!file.exists()) {
            throw GradleException(
                "There is no Penpot tokens file ($file). Run " +
                    "`./gradlew ${UpdatePenpotTokensTask.NAME}` and commit it"
            )
        }
        val componentsConfig =
            PenpotComponentsConfig(
                packageName = packageName.get(),
                themeName = themeName.get(),
                includes = componentsIncludes.get(),
                excludes = componentsExcludes.get(),
                material3Theme = themeSelection(),
            )
        val customMarks: Set<String> =
            try {
                PenpotMarks.customMarks(customMarks.get())
            } catch (exception: PenpotGenerationException) {
                throw GradleException(exception.message.orEmpty(), exception)
            }
        val components: String? =
            componentsFile.files.singleOrNull()?.takeIf(File::exists)?.readText()
        val drawings: PenpotGeneratedDrawings? = components?.let {
            PenpotDrawingGenerator(
                    drawings = PenpotComponents.parseDrawings(it, customMarks),
                    config = componentsConfig,
                )
                .generate()
        }
        val config =
            PenpotGeneratorConfig(
                packageName = packageName.get(),
                name = themeName.get(),
                tokenVisibility = tokenVisibility.get(),
                material3 =
                    PenpotMaterial3Config(
                            colors = material3Colors.get(),
                            typography = material3Typography.get(),
                            shapes = material3Shapes.get(),
                        )
                        .takeIf { material3.get() },
                hasIcons = drawings?.icons.orEmpty().isNotEmpty(),
                hasImages = drawings?.images.orEmpty().isNotEmpty(),
                material3Theme =
                    components?.let {
                        componentsConfig.material3ThemeOf(PenpotComponents.parse(it, customMarks))
                    },
            )
        val code: PenpotGeneratedCode =
            try {
                PenpotComposeGenerator(PenpotTokens.parse(file.readText()), config).generate()
            } catch (exception: PenpotGenerationException) {
                throw GradleException(exception.message.orEmpty(), exception)
            }
        code.warnings.forEach { warning -> logger.warn("w: Penpot: $warning") }

        val outputDir: File = outputDir.get().asFile
        outputDir.deleteRecursively()
        val packageDir: File = outputDir.resolve(packageName.get().replace(".", "/"))
        packageDir.mkdirs()
        packageDir.resolve(code.fileName).writeText(code.content)
    }

    public companion object {
        public const val NAME: String = "generatePenpotTokens"
    }
}
