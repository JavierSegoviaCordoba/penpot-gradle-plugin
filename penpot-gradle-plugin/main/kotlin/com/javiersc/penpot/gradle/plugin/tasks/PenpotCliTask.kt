package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.internal.PenpotProgramLines
import com.javiersc.penpot.gradle.plugin.internal.cli.CliAnswer
import com.javiersc.penpot.gradle.plugin.internal.cli.CliCommand
import com.javiersc.penpot.gradle.plugin.internal.cli.CliFormatException
import com.javiersc.penpot.gradle.plugin.internal.cli.CliVersionOutcome
import com.javiersc.penpot.gradle.plugin.internal.string
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.gradle.api.GradleException
import org.gradle.api.Task
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.process.ExecOperations

/** A task that uses `penpot-cli`. */
public interface PenpotCliTask : Task {

    /** The path of `penpot-cli`: the program, or its `main.mjs`, which runs with Node. */
    @get:Internal public val cli: Property<String>

    /** The version of `penpot-cli`, as what it does can change with another one. */
    @get:Input @get:Optional public val cliVersion: Property<String>

    /** The code of a `penpot-cli` that is on this computer: it can change with the same version. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public val cliCode: ConfigurableFileCollection
}

/** The Gradle property with the path of `penpot-cli`. */
internal const val PenpotCliProperty: String = "penpot.cli"

/** The directory with the `package.json` of [cli], or null without one. */
internal fun penpotCliDirectory(cli: File): File? =
    generateSequence(cli.absoluteFile.parentFile, File::getParentFile).firstOrNull {
        it.resolve("package.json").exists()
    }

/** The version that the `package.json` of [cli] says, or null without one. */
internal fun penpotCliVersion(cli: File): String? =
    penpotCliDirectory(cli)
        ?.resolve("package.json")
        ?.let { Json.parseToJsonElement(it.readText()) as? JsonObject }
        ?.string("version")

/**
 * Runs a [command] of `penpot-cli` with its [arguments] and gives how it ended, which the task
 * reads whole: a command that fails has an [outcome] too. What it is doing is told as it says it,
 * so a long work isn't silent. With an [account] it knows the server and the token. An answer that
 * can't be read fails, and says [afterwards] what to look at.
 *
 * TODO: download the program of its release, once there is one, when nobody says where it is.
 */
internal fun <T> PenpotCliTask.penpotCli(
    execOperations: ExecOperations,
    command: CliCommand,
    arguments: List<String>,
    outcome: KSerializer<T>,
    account: PenpotServerTask? = null,
    afterwards: String? = null,
): T {
    val cli: String =
        cli.orNull
            ?: throw GradleException(
                "$name needs penpot-cli, which has no release yet: set the `$PenpotCliProperty` " +
                    "Gradle property with the path of its `cli/main.mjs`"
            )
    if (!File(cli).exists()) throw GradleException("There is no penpot-cli in $cli")
    val program: List<String> =
        if (cli.endsWith(".mjs") || cli.endsWith(".js")) listOf("node", cli) else listOf(cli)
    val output = ByteArrayOutputStream()
    val progress = PenpotProgramLines { logger.lifecycle(it) }
    val result = execOperations.exec { spec ->
        spec.commandLine(program + command.word + arguments + "--json")
        // Never in the command, which other programs can read
        account?.let {
            spec.environment("PENPOT_CLI_SERVER", it.server.get())
            it.token.orNull?.let { token -> spec.environment("PENPOT_CLI_TOKEN", token) }
        }
        spec.standardOutput = output
        spec.errorOutput = progress
        spec.isIgnoreExitValue = true
    }
    progress.end()
    val text: String = output.toString(Charsets.UTF_8)
    val answer: CliAnswer<T> =
        try {
            CliAnswer.read(text, outcome)
        } catch (exception: CliFormatException) {
            throw GradleException(
                listOfNotNull(
                        "The answer of `penpot-cli ${command.word}`, which ended with " +
                            "${result.exitValue}, can't be read: ${exception.message}",
                        afterwards,
                        (progress.text + text).trim().takeLast(LogEnd).ifEmpty { null },
                    )
                    .joinToString("\n"),
                exception,
            )
        }
    if (answer.command != command) {
        throw GradleException(
            "`penpot-cli ${command.word}` answered as `penpot-cli ${answer.command.word}`"
        )
    }
    return answer.outcome
}

/**
 * Fails if this plugin can't read what [cli][PenpotCliTask.cli] answers. It goes before anything
 * that writes in Penpot, as it would be written and nobody would know its job.
 */
internal fun PenpotCliTask.checkPenpotCliFormat(execOperations: ExecOperations) {
    val outcome: CliVersionOutcome =
        penpotCli(
            execOperations,
            CliCommand.Version,
            emptyList(),
            CliVersionOutcome.serializer(),
            afterwards = "Nothing is written in Penpot",
        )
    when (outcome) {
        is CliVersionOutcome.Complete -> logger.info("penpot-cli ${outcome.version}")
        is CliVersionOutcome.Failed ->
            throw GradleException("penpot-cli can't be used: ${outcome.error.text}")
    }
}

private const val LogEnd: Int = 3_000
