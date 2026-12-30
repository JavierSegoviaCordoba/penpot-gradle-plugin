package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.internal.PenpotFixesHistory
import com.javiersc.penpot.gradle.plugin.internal.cli.CliCommand
import com.javiersc.penpot.gradle.plugin.internal.cli.CliWriteOutcome
import com.javiersc.penpot.gradle.plugin.internal.cli.failure
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import org.gradle.api.tasks.options.Option
import org.gradle.process.ExecOperations

/**
 * Takes back what a `penpotApply` wrote in Penpot, and nothing else: the last one that isn't
 * undone, or the one of `--id`. If somebody has changed the same after it, it writes nothing.
 */
@UntrackedTask(because = "It writes in Penpot")
public abstract class PenpotUndoTask
@Inject
constructor(private val execOperations: ExecOperations) :
    DefaultTask(), PenpotServerTask, PenpotCliTask {

    init {
        group = PenpotGroup
        description = "Takes back the fixes that penpotApply wrote in Penpot"
    }

    /** What `penpotApply` wrote. */
    @get:Internal public abstract val history: RegularFileProperty

    @get:Input
    @get:Optional
    @get:Option(option = "id", description = "The number of the penpotApply to take back, as 3")
    public abstract val id: Property<String>

    @get:Input
    @get:Option(option = "list", description = "Shows what penpotApply wrote, and undoes nothing")
    public abstract val list: Property<Boolean>

    @TaskAction
    public fun run() {
        val history = PenpotFixesHistory(history.get().asFile)
        val entries: List<PenpotFixesHistory.Entry> = history.entries()
        if (list.get()) {
            if (entries.isEmpty()) logger.lifecycle("penpotApply hasn't written anything")
            entries.forEach { entry ->
                val undone: String = if (entry.isUndone) " (undone)" else ""
                logger.lifecycle(
                    "${entry.number}  ${entry.date}$undone  ${entry.fixes.joinToString()}"
                )
            }
            return
        }
        val entry: PenpotFixesHistory.Entry =
            id.orNull?.let { id ->
                entries.firstOrNull { "${it.number}" == id }
                    ?: throw GradleException("penpotApply has no number $id: look at `--list`")
            }
                ?: entries.lastOrNull { !it.isUndone }
                ?: throw GradleException("There are no fixes to undo")
        if (entry.isUndone) throw GradleException("The number ${entry.number} is already undone")
        checkPenpotCliFormat(execOperations)
        val outcome: CliWriteOutcome =
            penpotCli(
                execOperations,
                CliCommand.Undo,
                listOf(entry.job),
                CliWriteOutcome.serializer(),
                account = this,
                afterwards = "`penpot-cli history` lists what it wrote",
            )
        outcome.failure?.let {
            throw GradleException("The number ${entry.number} isn't taken back. $it")
        }
        history.undone(entry.number)
        logger.lifecycle(
            "The fixes of the number ${entry.number} aren't in Penpot any more: " +
                entry.fixes.joinToString()
        )
    }

    public companion object {
        public const val NAME: String = "penpotUndo"
    }
}
