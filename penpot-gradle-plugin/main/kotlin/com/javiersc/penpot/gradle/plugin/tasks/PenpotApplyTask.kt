package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.internal.PenpotFault
import com.javiersc.penpot.gradle.plugin.internal.PenpotFixesHistory
import com.javiersc.penpot.gradle.plugin.internal.string
import java.time.Instant
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlinx.serialization.json.JsonObject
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
        val chosen: List<PenpotFault> =
            only.orNull?.let { chosen(it, faults) } ?: faults.filter { it.hasFix && !it.asks }
        if (only.orNull == null) tellTheRest(faults)
        if (chosen.isEmpty()) {
            logger.lifecycle("There is nothing to fix with only one right answer")
            return
        }
        val design: String = designDirectory.get().asFile.absolutePath
        val ids: String = chosen.joinToString(",", transform = PenpotFault::id)
        val output: String =
            penpotCli(
                execOperations = execOperations,
                arguments = listOf("fix", "--design", design, "--only", ids, "--json"),
                account = this,
                failure = "The design isn't fixed",
            )
        val answer: JsonObject? = penpotCliJson(output)
        if (answer?.string("state") == NothingToChange) {
            logger.lifecycle("The design already has these fixes: nothing is written")
            return
        }
        val job: String =
            answer?.string("job")
                ?: throw GradleException(
                    "penpot-cli didn't say how to undo the fixes. `penpot-cli history` lists " +
                        "what it wrote:\n$output"
                )
        val date: String = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString()
        val number: Int =
            PenpotFixesHistory(history.get().asFile)
                .add(job = job, date = date, fixes = chosen.map(PenpotFault::id))
        logger.lifecycle(
            "Fixed in Penpot: ${chosen.size}. It is the number $number: " +
                "`./gradlew ${PenpotUndoTask.NAME}` takes it back\n" +
                chosen.joinToString("\n") { "  - ${it.id}: ${it.fix}" }
        )
    }

    private fun chosen(only: String, faults: List<PenpotFault>): List<PenpotFault> =
        only.split(",").map(String::trim).filter(String::isNotEmpty).distinct().map { id ->
            val fault: PenpotFault =
                faults.firstOrNull { it.id == id }
                    ?: throw GradleException("The design has no fault named `$id`")
            if (!fault.hasFix) {
                val why: String = fault.why?.let { ": $it" }.orEmpty()
                throw GradleException("`$id` has to be fixed by hand in Penpot$why")
            }
            fault
        }

    /** What is left without `--only`. */
    private fun tellTheRest(faults: List<PenpotFault>) {
        val asks: List<PenpotFault> = faults.filter { it.hasFix && it.asks }
        if (asks.isNotEmpty()) {
            logger.lifecycle(
                "You decide these ${asks.size}, which aren't written without their name:\n" +
                    asks.joinToString("\n") { "  - ${it.fix}: `--only=${it.id}`" }
            )
        }
        val byHand: List<PenpotFault> = faults.filterNot(PenpotFault::hasFix)
        if (byHand.isNotEmpty()) {
            logger.lifecycle(
                "To fix by hand: ${byHand.size}\n" +
                    byHand.joinToString("\n") { "  - ${it.id}: ${it.layer}: ${it.problem}" }
            )
        }
    }

    public companion object {
        public const val NAME: String = "penpotApply"

        /** The state of `penpot-cli` when the files are already as they would be. */
        private const val NothingToChange: String = "NOTHING TO CHANGE"
    }
}
