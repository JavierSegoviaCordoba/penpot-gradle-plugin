package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.internal.PenpotFault
import com.javiersc.penpot.gradle.plugin.internal.cli.CliRepair
import java.io.File
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/** Fails if the design has faults, and says how to fix each one. */
@DisableCachingByDefault(because = "It only reads the faults")
public abstract class PenpotCheckTask : DefaultTask() {

    init {
        group = PenpotGroup
        description = "Checks that the Penpot design has no faults"
    }

    /** What `penpotAnalyze` leaves. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public abstract val analysisDirectory: DirectoryProperty

    @TaskAction
    public fun run() {
        val analysis: File = analysisDirectory.get().asFile
        val all: List<PenpotFault> =
            PenpotFault.read(analysis.resolve(PenpotAnalyzeTask.FaultsFile).readText())
        val (warnings: List<PenpotFault>, faults: List<PenpotFault>) =
            all.partition(PenpotFault::isWarning)
        val page: String =
            analysis
                .resolve(PenpotAnalyzeTask.PageFile)
                .toURI()
                .toString()
                .replace("file:/", "file:///")
        if (warnings.isNotEmpty()) {
            logger.warn(
                "w: Penpot: ${warnings.size} faults of what isn't finished, as the screens under " +
                    "construction: $page\n${list(warnings)}"
            )
        }
        if (faults.isEmpty()) return
        throw GradleException(
            "The Penpot design has ${faults.size} ${if (faults.size == 1) "fault" else "faults"}: " +
                "$page\n${list(faults)}"
        )
    }

    private fun list(faults: List<PenpotFault>): String {
        val lines: List<String> =
            faults.take(Shown).map { fault ->
                val place: String =
                    listOf(fault.file, fault.layer).filter(String::isNotEmpty).joinToString(" > ")
                "  - ${fault.id}: $place: ${fault.problem} → ${fault.howToFix()}"
            }
        val more: Int = faults.size - lines.size
        val rest: List<String> =
            if (more > 0) listOf("  - and $more more, which are in the page") else emptyList()
        return (lines + rest).joinToString("\n")
    }

    private fun PenpotFault.howToFix(): String {
        val apply = "./gradlew ${PenpotApplyTask.NAME}"
        return when (val repair: CliRepair = repair) {
            is CliRepair.Sure -> "${repair.fix}, with `$apply`"
            is CliRepair.Proposed -> "you decide: ${repair.fix}, with `$apply --only=$id`"
            is CliRepair.Choice ->
                if (repair.options.isEmpty()) {
                    "by hand in Penpot, as none of its fixes can be written: " +
                        repair.discarded.joinToString("; ") { "${it.fix}: ${it.why}" }
                } else {
                    "you choose: " +
                        repair.options.joinToString(", or ") {
                            "${it.fix}, with `$apply --only=${it.id}`"
                        }
                }
            is CliRepair.Impossible ->
                "by hand in Penpot, as its fix can't be written: ${repair.why}"
            is CliRepair.ByHand -> if (file.isEmpty()) "by hand" else "by hand in Penpot"
        }
    }

    public companion object {
        public const val NAME: String = "penpotCheck"

        /** With more, the first ones can't be seen in a terminal. */
        private const val Shown: Int = 50
    }
}
