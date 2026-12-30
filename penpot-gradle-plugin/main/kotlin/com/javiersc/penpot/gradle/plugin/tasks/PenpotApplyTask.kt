package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.internal.PenpotFault
import com.javiersc.penpot.gradle.plugin.internal.PenpotFixesHistory
import com.javiersc.penpot.gradle.plugin.internal.cli.CliCommand
import com.javiersc.penpot.gradle.plugin.internal.cli.CliRepair
import com.javiersc.penpot.gradle.plugin.internal.cli.CliWriteOutcome
import com.javiersc.penpot.gradle.plugin.internal.cli.failure
import java.time.Instant
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import org.gradle.api.tasks.options.Option
import org.gradle.process.ExecOperations

/**
 * Writes in Penpot the fixes of the design, all of them or none: the ones with only one right
 * answer, or the ones of `--only`. It writes nothing if somebody changes the design meanwhile.
 */
@UntrackedTask(because = "It writes in Penpot")
public abstract class PenpotApplyTask
@Inject
constructor(private val execOperations: ExecOperations) :
    DefaultTask(), PenpotServerTask, PenpotCliTask {

    init {
        group = PenpotGroup
        description = "Writes in Penpot the fixes of the design"
    }

    /** What `penpotAnalyze` leaves. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public abstract val analysisDirectory: DirectoryProperty

    /** The design where the faults were found, which has to be still the one of Penpot. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public abstract val designDirectory: DirectoryProperty

    /** The fixed version of the design, which can't be changed. */
    @get:Input @get:Optional public abstract val version: Property<String>

    /** What was written before, for `penpotUndo`. */
    @get:Internal public abstract val history: RegularFileProperty

    /** The names of the fixes, as `button-primary-color`, with commas; all of them without it. */
    @get:Input
    @get:Optional
    @get:Option(option = "only", description = "The fixes to write, as button-primary-color")
    public abstract val only: Property<String>

    @TaskAction
    public fun run() {
        version.orNull?.let {
            throw GradleException(
                "The design is the version `$it`, which can't be changed: remove `version`, or " +
                    "the `penpot.version` Gradle property, to fix the design of now"
            )
        }
        val faults: List<PenpotFault> =
            PenpotFault.read(
                analysisDirectory.get().asFile.resolve(PenpotAnalyzeTask.FaultsFile).readText()
            )
        val chosen: List<Fix> = only.orNull?.let { chosen(it, faults) } ?: sure(faults)
        if (only.orNull == null) tellTheRest(faults)
        if (chosen.isEmpty()) {
            logger.lifecycle("There is nothing to fix with only one right answer")
            return
        }
        checkPenpotCliFormat(execOperations)
        val design: String = designDirectory.get().asFile.absolutePath
        val outcome: CliWriteOutcome =
            penpotCli(
                execOperations = execOperations,
                command = CliCommand.Fix,
                arguments =
                    listOf(
                        "--design",
                        design,
                        "--only",
                        chosen.joinToString(",", transform = Fix::id),
                    ),
                outcome = CliWriteOutcome.serializer(),
                account = this,
                afterwards = "`penpot-cli history` lists what it wrote",
            )
        if (outcome is CliWriteOutcome.NothingToChange) {
            logger.lifecycle("The design already has these fixes: nothing is written")
            return
        }
        if (outcome !is CliWriteOutcome.Saved) {
            throw GradleException("The design isn't fixed. ${outcome.failure}")
        }
        val date: String = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString()
        val number: Int =
            PenpotFixesHistory(history.get().asFile)
                .add(job = outcome.job, date = date, fixes = chosen.map(Fix::id))
        logger.lifecycle(
            "Fixed in Penpot: ${chosen.size}. It is the number $number: " +
                "`./gradlew ${PenpotUndoTask.NAME}` takes it back\n" +
                chosen.joinToString("\n") { "  - ${it.id}: ${it.text}" }
        )
    }

    /** What is written, by the name that `penpot-cli` gives it. */
    private data class Fix(val id: String, val text: String)

    /** The fixes with only one right answer. */
    private fun sure(faults: List<PenpotFault>): List<Fix> = faults.mapNotNull { fault ->
        (fault.repair as? CliRepair.Sure)?.let { Fix(fault.id, it.fix) }
    }

    private fun chosen(only: String, faults: List<PenpotFault>): List<Fix> =
        only.split(",").map(String::trim).filter(String::isNotEmpty).distinct().map { id ->
            faults.firstOrNull { it.id == id }?.let(::fixOf)
                ?: optionOf(id, faults)
                ?: throw GradleException("The design has no fault named `$id`")
        }

    private fun fixOf(fault: PenpotFault): Fix {
        val id: String = fault.id
        return when (val repair: CliRepair = fault.repair) {
            is CliRepair.Sure -> Fix(id, repair.fix)
            is CliRepair.Proposed -> Fix(id, repair.fix)
            is CliRepair.Choice ->
                throw GradleException(
                    if (repair.options.isEmpty()) {
                        "`$id` has to be fixed by hand in Penpot: none of its fixes can be written"
                    } else {
                        "`$id` has several fixes, name one of them:\n${options(repair)}"
                    }
                )
            is CliRepair.Impossible ->
                throw GradleException("`$id` has to be fixed by hand in Penpot: ${repair.why}")
            is CliRepair.ByHand -> throw GradleException("`$id` has to be fixed by hand in Penpot")
        }
    }

    /** The one of the fixes of a fault that is named [id], as `card-color:2`. */
    private fun optionOf(id: String, faults: List<PenpotFault>): Fix? {
        val choices: List<CliRepair.Choice> =
            faults.map(PenpotFault::repair).filterIsInstance<CliRepair.Choice>()
        choices
            .flatMap { it.discarded }
            .firstOrNull { it.id == id }
            ?.let {
                throw GradleException("`$id` can't be written: ${it.why}")
            }
        return choices.flatMap { it.options }.firstOrNull { it.id == id }?.let { Fix(id, it.fix) }
    }

    private fun options(choice: CliRepair.Choice): String =
        choice.options.joinToString("\n") { "  - ${it.fix}: `--only=${it.id}`" }

    /** What is left without `--only`. */
    private fun tellTheRest(faults: List<PenpotFault>) {
        val asks: List<String> = faults.mapNotNull { fault ->
            when (val repair: CliRepair = fault.repair) {
                is CliRepair.Proposed -> "  - ${repair.fix}: `--only=${fault.id}`"
                is CliRepair.Choice -> options(repair).ifEmpty { null }
                else -> null
            }
        }
        if (asks.isNotEmpty()) {
            logger.lifecycle(
                "You decide these ${asks.size}, which aren't written without their name:\n" +
                    asks.joinToString("\n")
            )
        }
        val byHand: List<PenpotFault> = faults.filter { fault ->
            when (val repair: CliRepair = fault.repair) {
                is CliRepair.Sure,
                is CliRepair.Proposed -> false
                is CliRepair.Choice -> repair.options.isEmpty()
                is CliRepair.Impossible,
                is CliRepair.ByHand -> true
            }
        }
        if (byHand.isNotEmpty()) {
            logger.lifecycle(
                "To fix by hand: ${byHand.size}\n" +
                    byHand.joinToString("\n") { "  - ${it.id}: ${it.layer}: ${it.problem}" }
            )
        }
    }

    public companion object {
        public const val NAME: String = "penpotApply"
    }
}
