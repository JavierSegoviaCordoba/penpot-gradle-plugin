package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.PenpotExtension
import com.javiersc.penpot.gradle.plugin.internal.PenpotCheckedDesign
import com.javiersc.penpot.gradle.plugin.internal.PenpotDesign
import com.javiersc.penpot.gradle.plugin.internal.PenpotDesignCheck
import com.javiersc.penpot.gradle.plugin.internal.PenpotDesignSource
import com.javiersc.penpot.gradle.plugin.internal.PenpotFault
import com.javiersc.penpot.gradle.plugin.internal.PenpotFixesPage
import com.javiersc.penpot.gradle.plugin.internal.PenpotGenerationException
import com.javiersc.penpot.gradle.plugin.internal.PenpotResources
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotStringEntry
import com.javiersc.penpot.gradle.plugin.internal.PenpotStringValue
import com.javiersc.penpot.gradle.plugin.internal.PenpotStringsXml
import com.javiersc.penpot.gradle.plugin.internal.PenpotTranslationCheck
import com.javiersc.penpot.gradle.plugin.internal.asFaults
import com.javiersc.penpot.gradle.plugin.internal.cli.CliCommand
import com.javiersc.penpot.gradle.plugin.internal.cli.CliFault
import com.javiersc.penpot.gradle.plugin.internal.cli.CliFaultsOutcome
import com.javiersc.penpot.gradle.plugin.internal.cli.CliRepair
import com.javiersc.penpot.gradle.plugin.internal.cli.withPictures
import com.javiersc.penpot.gradle.plugin.internal.textReport
import java.io.File
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations

/**
 * Looks for the faults of the design, with every rule of the generation and with `penpot-cli`,
 * which knows how to fix some of them. It never fails for them: `penpotCheck` does, and
 * `penpotApply` writes the fixes.
 */
@CacheableTask
public abstract class PenpotAnalyzeTask
@Inject
constructor(private val execOperations: ExecOperations) :
    DefaultTask(), PenpotDesignTask, PenpotCliTask {

    /** If the fixed texts are strings of the resources, so every text has to say what it is. */
    @get:Input public abstract val hasStrings: Property<Boolean>

    /** If what a copy changes by hand of its component, as the color of a layer, isn't a fault. */
    @get:Input public abstract val allowsHandChanges: Property<Boolean>

    /** If a click whose screen isn't drawn yet is only reported, and not a fault. */
    @get:Input public abstract val allowsMissing: Property<Boolean>

    /** The translations, as `values-es/strings.xml`. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public abstract val translations: ConfigurableFileCollection

    /** The languages that are checked although they have no file. */
    @get:Input public abstract val languages: ListProperty<String>

    /** If a translation that isn't complete is a fault, and not only a warning. */
    @get:Input public abstract val strictTranslations: Property<Boolean>

    /** The faults, in `faults.json`, the page that shows them, and the report of the rules. */
    @get:OutputDirectory public abstract val directory: DirectoryProperty

    @TaskAction
    public fun run(): Unit = failing {
        val directory: File = directory.get().asFile
        directory.deleteRecursively()
        directory.mkdirs()
        val source: PenpotDesignSource =
            source() ?: throw GradleException("There is no design: `penpotDownload` left no files")
        val library: String =
            designFolder.entries().firstOrNull { it.id == fileId.get() }?.name.orEmpty()
        val checked: PenpotCheckedDesign = check(source)
        directory.resolve(ReportFile).writeText(checked.textReport())
        val known: List<PenpotFault> = ofCli(directory)
        val withoutToken: Set<Pair<String, String>> =
            known.filter { WithoutToken in it.problem }.map { it.layer.ends() }.toSet()
        val own: List<PenpotFault> =
            checked.asFaults(library).filterNot {
                // `penpot-cli` says the same of the same layer, and it can have its fix
                it.id.endsWith(TokensEnd) && it.layer.ends() in withoutToken
            }
        val faults: List<PenpotFault> =
            PenpotFault.named(known + own + source.blueprint.asFaults() + translations(source))
        directory.resolve(FaultsFile).writeText(PenpotFault.write(faults))
        PenpotFixesPage.write(faults, directory, "./gradlew ${PenpotApplyTask.NAME}")
    }

    private fun check(source: PenpotDesignSource): PenpotCheckedDesign {
        val design: PenpotDesign? =
            source.components?.let { design(source.tokens, it, source.screens) }
        return PenpotDesignCheck.check(
            design = design,
            screens = source.screens,
            hasStrings = hasStrings.get(),
            allowsHandChanges = allowsHandChanges.get(),
            allowsMissing = allowsMissing.get(),
            tokens = { problemsOfTokens(source) },
        )
    }

    /** What is wrong in the tokens, whose theme isn't kept. */
    private fun problemsOfTokens(source: PenpotDesignSource): List<String> =
        try {
            theme(source, PenpotExtension.Visibility.Private.keyword)
            emptyList()
        } catch (exception: PenpotGenerationException) {
            exception.messages
        }

    /** The faults that `penpot-cli` finds, with the paths of their pictures from [directory]. */
    private fun ofCli(directory: File): List<PenpotFault> {
        if (!cli.isPresent) {
            logger.warn(
                "w: Penpot: without penpot-cli the design is only checked with the rules of the " +
                    "generator. Set the `$PenpotCliProperty` Gradle property with its path"
            )
            return emptyList()
        }
        val out: File = temporaryDir
        out.deleteRecursively()
        out.mkdirs()
        val outcome: CliFaultsOutcome =
            penpotCli(
                execOperations,
                CliCommand.Fixes,
                listOf("--design", designFolder.directory.absolutePath) +
                    listOf("--out", out.absolutePath),
                CliFaultsOutcome.serializer(),
            )
        val found: List<CliFault> =
            when (outcome) {
                is CliFaultsOutcome.Complete -> outcome.faults
                is CliFaultsOutcome.Partial ->
                    throw GradleException(
                        "The design isn't checked whole, penpot-cli couldn't look at:\n" +
                            outcome.notLooked.joinToString("\n") {
                                "  - ${it.file.name}: ${it.why}"
                            }
                    )
                is CliFaultsOutcome.Failed ->
                    throw GradleException("The design isn't checked: ${outcome.error.text}")
            }
        val faults: List<PenpotFault> = found.map { fault ->
            val moved: CliRepair = fault.repair.withPictures { move(it, out, directory) }
            PenpotFault.of(fault).copy(repair = moved)
        }
        out.deleteRecursively()
        return faults
    }

    /** Takes the [picture] of [out] to [directory], and gives its path there. */
    private fun move(picture: String, out: File, directory: File): String {
        val file: File = out.resolve(picture)
        val path: String = "$Images/" + file.relativeTo(out).invariantSeparatorsPath
        val target: File = directory.resolve(path)
        // Several faults of a board can have the same one
        if (!target.exists()) file.copyTo(target)
        return path
    }

    /** What the translations lack of the strings that the screens have now. */
    private fun translations(source: PenpotDesignSource): List<PenpotFault> {
        val components: String = source.components ?: return emptyList()
        val screens: String = source.drawnScreens ?: return emptyList()
        if (!hasStrings.get()) return emptyList()
        val design: PenpotDesign = design(source.tokens, components, screens)
        val entries: List<PenpotStringEntry> =
            design
                .screens(
                    screens = screens,
                    components = design.components(screensHaveClicks = true),
                    // Only the strings are read, not the code that has them
                    stringResources = PenpotResources(packageName.get(), "Res"),
                    exampleKey = source.blueprint::exampleKey,
                )
                .strings
                ?.entries
                .orEmpty()
        val english: Map<String, PenpotStringValue> = entries.associate {
            it.key to PenpotStringValue.of(it)
        }
        val blueprint: Set<String> = source.blueprint.languages
        val files: Map<String, File> =
            translations.files.filter(File::exists).associateBy {
                it.parentFile.name.removePrefix(ValuesPrefix)
            }
        return (files.keys + languages.get() + blueprint).sorted().flatMap { language ->
            PenpotTranslationCheck.of(
                    language = language,
                    translation =
                        source.blueprint.translation(language, entries) +
                            files[language]
                                ?.let { PenpotStringsXml.read(it.readText(), it.path) }
                                .orEmpty(),
                    english = english,
                )
                .asFaults(strictTranslations.get())
        }
    }

    /** The first and the last layer of a path, which are the ones that every tool writes. */
    private fun String.ends(): Pair<String, String> =
        substringBefore(Separator).trim() to substringAfterLast(Separator).trim()

    public companion object {
        public const val NAME: String = "penpotAnalyze"

        /** The faults of the design, which `penpotCheck` and `penpotApply` read. */
        internal const val FaultsFile: String = "faults.json"

        internal const val PageFile: String = "index.html"

        private const val ReportFile: String = "design.txt"

        private const val Images: String = "images"

        /** What the name of a directory of the texts of a language starts with, as `values-es`. */
        internal const val ValuesPrefix: String = "values-"

        private const val Separator: String = " > "

        private val TokensEnd: String = "-" + PenpotFault.id(PenpotScreenRule.Tokens.name)

        /** What `penpot-cli` says of a value without a token. */
        private const val WithoutToken: String = "without a token"
    }
}
