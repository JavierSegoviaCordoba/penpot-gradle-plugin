package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.PenpotExtension
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotDesign
import com.javiersc.penpot.gradle.plugin.internal.PenpotDesignSource
import com.javiersc.penpot.gradle.plugin.internal.PenpotFonts
import com.javiersc.penpot.gradle.plugin.internal.PenpotGeneratedCode
import com.javiersc.penpot.gradle.plugin.internal.PenpotGeneratedComponents
import com.javiersc.penpot.gradle.plugin.internal.PenpotGeneratedFile
import com.javiersc.penpot.gradle.plugin.internal.PenpotGeneratedScreens
import com.javiersc.penpot.gradle.plugin.internal.PenpotResources
import com.javiersc.penpot.gradle.plugin.internal.PenpotStringValue
import com.javiersc.penpot.gradle.plugin.internal.PenpotStringsXml
import com.javiersc.penpot.gradle.plugin.internal.allWarnings
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintDesign
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintNote
import com.javiersc.penpot.gradle.plugin.internal.inspector.PenpotInspectorConfig
import com.javiersc.penpot.gradle.plugin.internal.inspector.PenpotInspectorFiles
import com.javiersc.penpot.gradle.plugin.internal.inspector.PenpotInspectorPieces
import com.javiersc.penpot.gradle.plugin.internal.penpotFail
import com.javiersc.penpot.gradle.plugin.internal.strictError
import com.javiersc.penpot.gradle.plugin.internal.textReport
import java.io.File
import kotlinx.serialization.json.JsonObject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Nested
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

/**
 * Generates the code of the design: its theme, a composable per component and per screen, and their
 * resources, the images and the strings in the language of the design.
 *
 * A component or a screen that breaks a rule isn't generated, or has a box in the place of the
 * layer, and it is reported with a warning and in [reportDirectory]. With [strictComponents] and
 * [strictScreens] the build also fails for it, once everything is written.
 */
@CacheableTask
public abstract class PenpotGenerateTask : DefaultTask(), PenpotDesignTask {

    init {
        group = PenpotGroup
        description = "Generates the Compose code of the Penpot design"
    }

    @get:Input public abstract val tokenVisibility: Property<String>

    /** If a component that breaks a rule fails the build. */
    @get:Input public abstract val strictComponents: Property<Boolean>

    /** If a screen that breaks a rule fails the build. */
    @get:Input public abstract val strictScreens: Property<Boolean>

    /** If a click whose screen isn't drawn yet is only reported, and not a fault. */
    @get:Input public abstract val allowsMissing: Property<Boolean>

    /** If the fixed texts of the screens are strings of the resources. */
    @get:Input public abstract val hasStrings: Property<Boolean>

    /** The name of the file of the strings, as `strings.xml`. */
    @get:Input public abstract val stringsFileName: Property<String>

    /**
     * The package of the class of the resources of Compose, which has the images and the strings.
     * Without it, as without the plugin of Compose, the images are in the code.
     */
    @get:Input @get:Optional public abstract val resourcesPackage: Property<String>

    /** The name of the class of the resources, as `Res`. */
    @get:Input @get:Optional public abstract val resourcesClass: Property<String>

    /** The scales of the pictures of the boards by width, which their samples are drawn at. */
    @get:Input public abstract val referenceScales: MapProperty<String, Double>

    /** The inspector of the design, for the builds that ask for it. */
    @get:Nested public abstract val inspector: PenpotInspectorInputs

    @get:OutputDirectory public abstract val kotlinDirectory: DirectoryProperty

    /**
     * The images, in `drawable`, and the strings, in `values`, with the translations that Penpot
     * Blueprint has, as the ones in `values-es`.
     */
    @get:OutputDirectory public abstract val resourcesDirectory: DirectoryProperty

    /** What is generated and what isn't, with why: `components.txt` and `screens.txt`. */
    @get:OutputDirectory public abstract val reportDirectory: DirectoryProperty

    @TaskAction public fun run(): Unit = failing { generate(source()) }

    /** Generates the code of [source], or none without a design. */
    internal fun generate(source: PenpotDesignSource?): Unit = failing {
        val code: MutableMap<String, String> = sortedMapOf()
        val resources: MutableMap<String, String> = sortedMapOf()
        val reports: MutableMap<String, String> = sortedMapOf()
        val errors: MutableList<String> = mutableListOf()

        fun add(name: String, content: String) {
            if (code.put(name, content) != null) {
                penpotFail(
                    "Two parts of the design generate the file $name: rename one of them in Penpot"
                )
            }
        }

        PenpotFonts.problems(fontFiles).forEach {
            warn("the font $it, so its texts rest at the height of any other one")
        }
        if (source == null) {
            logger.warn("w: Penpot: there is no design, so nothing is generated")
        } else {
            val theme: PenpotGeneratedCode = theme(source, tokenVisibility.get())
            theme.warnings.forEach(::warn)
            add(theme.fileName, theme.content)
            source.blueprint.tell()?.let(errors::add)
            val components: PenpotGeneratedComponents? =
                source.components?.let {
                    design(
                            tokens = source.tokens,
                            components = it,
                            screens = source.drawnScreens,
                            resources = images(),
                            isInspected = inspector.active.get(),
                        )
                        .components()
                }
            components?.let { result ->
                result.files.forEach { add(it.fileName, it.content) }
                result.drawables.forEach { resources["drawable/${it.fileName}"] = it.content }
                reports[ComponentsReport] = result.textReport()
                result.tell()?.let(errors::add)
            }
            val screens: PenpotGeneratedScreens? =
                if (source.components == null || source.screens == null) null
                else screens(source, components = source.components)
            screens?.let { result ->
                result.files.forEach { (name, content) -> add(name, content) }
                result.strings?.let { strings ->
                    resources["values/${stringsFileName.get()}"] =
                        PenpotStringsXml.write(strings.entries)
                    source.blueprint.languages.forEach { language ->
                        val translation: Map<String, PenpotStringValue> =
                            source.blueprint.translation(language, strings.entries)
                        if (translation.isNotEmpty()) {
                            resources["values-$language/${stringsFileName.get()}"] =
                                PenpotStringsXml.writeTranslation(translation)
                        }
                    }
                }
                reports[ScreensReport] = result.textReport()
                result.tell()?.let(errors::add)
            }
            inspector(source, components, screens?.generated.orEmpty()).forEach {
                add(it.fileName, it.content)
            }
        }

        val packageDirectory: String = packageName.get().replace(".", "/")
        write(kotlinDirectory, code.mapKeys { "$packageDirectory/${it.key}" })
        write(resourcesDirectory, resources)
        write(reportDirectory, reports)
        if (errors.isNotEmpty()) throw GradleException((errors + Boxes).joinToString("\n\n"))
    }

    private fun screens(
        source: PenpotDesignSource,
        components: JsonObject,
    ): PenpotGeneratedScreens {
        val screens: JsonObject = source.drawnScreens ?: JsonObject(emptyMap())
        val design: PenpotDesign =
            design(source.tokens, components, screens, isInspected = inspector.active.get())
        return design.screens(
            screens = screens,
            components = design.components(screensHaveClicks = true),
            stringResources = if (hasStrings.get()) strings() else null,
            exampleKey = source.blueprint::exampleKey,
            referenceScales = referenceScales.get(),
            allowsMissing = allowsMissing.get(),
        )
    }

    /** The code of the inspector, for the [components] and the [screens] by their widths. */
    private fun inspector(
        source: PenpotDesignSource,
        components: PenpotGeneratedComponents?,
        screens: Map<String, List<String>>,
    ): List<PenpotGeneratedFile> {
        if (!inspector.enabled.get()) return emptyList()
        val files = PenpotInspectorFiles(packageName.get())
        val config: PenpotInspectorConfig =
            inspector.config(hasStories = storybook.get()) ?: return files.stub()
        val pieces: PenpotInspectorPieces =
            PenpotInspectorPieces.of(
                config = config,
                packageName = packageName.get(),
                files = source.places,
                library = fileId.get(),
                screenFiles = screenFiles.get().map { it.id },
                components = components,
                screens = screens,
            )
        inspector.warnings(hasStories = storybook.get()).forEach(::warn)
        return files.inspector(config, pieces)
    }

    private fun images(): PenpotResources? =
        resourcesPackage.orNull?.let { packageName ->
            PenpotResources(packageName = packageName, className = resourcesClass.get())
        }

    private fun strings(): PenpotResources =
        images()
            ?: throw GradleException(
                "The strings of the Penpot screens are resources of Compose: apply the plugin " +
                    "`org.jetbrains.compose`, or remove `strings {}`"
            )

    /**
     * Warns of what Penpot Blueprint says and the code doesn't have, or gives the error of what the
     * design has to change if a fault of it fails the build.
     */
    private fun BlueprintDesign.tell(): String? {
        val (faults: List<BlueprintNote>, others: List<BlueprintNote>) =
            notes.partition { it.isFault }
        others.forEach { warn("Blueprint: ${it.text}") }
        val (lacks: List<BlueprintNote>, wrong: List<BlueprintNote>) =
            faults.partition { it.isLack }
        val lacking: String? = BlueprintNote.lacking(lacks)
        if (wrong.isEmpty()) return lacking
        val message: String =
            "Penpot Blueprint says what the generator can't do: change it in Penpot and build " +
                "again.\n" +
                wrong.joinToString("\n") { "  - ${it.text}" }
        if (strictComponents.get() || strictScreens.get()) {
            return listOfNotNull(message, lacking).joinToString("\n\n")
        }
        logger.warn("w: $message")
        return lacking
    }

    /** Warns of what is wrong in the components, or gives the error if they fail the build. */
    private fun PenpotGeneratedComponents.tell(): String? {
        warnings.forEach(::warn)
        if (violations.isEmpty()) return null
        if (strictComponents.get()) return strictError(reportPath = path(ComponentsReport))
        violations.groupBy(PenpotComponentViolation::component).forEach { (component, violations) ->
            logger.warn(
                "w: The Penpot component `$component` is not generated:\n" +
                    violations.joinToString("\n") { "  - ${it.message}" }
            )
        }
        return null
    }

    /** Warns of what is wrong in the screens, or gives the error if they fail the build. */
    private fun PenpotGeneratedScreens.tell(): String? {
        allWarnings.forEach(::warn)
        val undecided: Int = strings?.undecided.orEmpty().size
        if (undecided > 0) {
            warn(
                "$undecided texts have words and a number or a quote, so they can be strings or " +
                    "data, and they are parameters until Penpot Blueprint says it. Report: " +
                    path(ScreensReport)
            )
        }
        lacks.forEach { warn("the design lacks $it, so its screen has no sample") }
        if (faults.isEmpty()) return null
        val message: String =
            "The Penpot screens break the rules of the generator: fix them in Penpot and build " +
                "again. Report: ${path(ScreensReport)}\n" +
                faults.joinToString("\n") { "  - $it" }
        if (strictScreens.get()) return message
        logger.warn("w: $message")
        return null
    }

    private fun warn(message: String) {
        logger.warn("w: Penpot: $message")
    }

    private fun path(report: String): String = reportDirectory.file(report).get().asFile.path

    private fun write(directory: DirectoryProperty, files: Map<String, String>) {
        val root: File = directory.get().asFile
        root.deleteRecursively()
        root.mkdirs()
        files.forEach { (path, content) ->
            root.resolve(path).apply {
                parentFile.mkdirs()
                writeText(content)
            }
        }
    }

    public companion object {
        public const val NAME: String = "penpotGenerate"

        private const val ComponentsReport: String = "components.txt"

        private const val ScreensReport: String = "screens.txt"

        /** How to go on without the pieces that are wrong, which nothing does on its own. */
        private const val Boxes: String =
            "To go on with a box in the place of each one, build with " +
                "`-P${PenpotExtension.BoxesProperty}=true`"
    }
}
