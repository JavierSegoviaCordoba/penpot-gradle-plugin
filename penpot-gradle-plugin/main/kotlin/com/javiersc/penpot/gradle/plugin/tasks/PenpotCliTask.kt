package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.internal.PenpotProgramLines
import com.javiersc.penpot.gradle.plugin.internal.string
import java.io.File
import kotlinx.serialization.SerializationException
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
 * Runs `penpot-cli` with [arguments] and gives its answer. What it is doing is told as it says it,
 * so a long work isn't silent. [failure] goes with its error, which is any exit code out of
 * [success]. With an [account] it knows the server and the token.
 *
 * TODO: download the program of its release, once there is one, when nobody says where it is.
 */
internal fun PenpotCliTask.penpotCli(
    execOperations: ExecOperations,
    arguments: List<String>,
    account: PenpotServerTask? = null,
    failure: String? = null,
    success: Set<Int> = setOf(0),
): String {
    val cli: String =
        cli.orNull
            ?: throw GradleException(
                "$name needs penpot-cli, which has no release yet: set the `$PenpotCliProperty` " +
                    "Gradle property with the path of its `cli/main.mjs`"
            )
    if (!File(cli).exists()) throw GradleException("There is no penpot-cli in $cli")
    val program: List<String> =
        if (cli.endsWith(".mjs") || cli.endsWith(".js")) listOf("node", cli) else listOf(cli)
    val answer = PenpotProgramLines { logger.info(it) }
    val progress = PenpotProgramLines { logger.lifecycle(it) }
    val result = execOperations.exec { spec ->
        spec.commandLine(program + arguments)
        // Never in the command, which other programs can read
        account?.let {
            spec.environment("PENPOT_CLI_SERVER", it.server.get())
            it.token.orNull?.let { token -> spec.environment("PENPOT_CLI_TOKEN", token) }
        }
        spec.standardOutput = answer
        spec.errorOutput = progress
        spec.isIgnoreExitValue = true
    }
    answer.end()
    progress.end()
    if (result.exitValue !in success) {
        throw GradleException(
            listOfNotNull(
                    failure,
                    "penpot-cli failed with ${result.exitValue}:\n" +
                        (penpotCliError(answer.text)
                            ?: (progress.text + answer.text).takeLast(LogEnd)),
                )
                .joinToString(". ")
        )
    }
    return answer.text
}

/** What an answer of `--json` says of its error, or null if it isn't one. */
private fun penpotCliError(answer: String): String? {
    val json: JsonObject = penpotCliJson(answer) ?: return null
    val error: String = json.string("error") ?: return null
    return listOfNotNull(
            "${json.string("state") ?: "ERROR"}: $error",
            json.string("job")?.let { "Its job is `$it`" },
        )
        .joinToString("\n")
}

/** The [answer] of a command with `--json`, or null if it isn't an object. */
internal fun penpotCliJson(answer: String): JsonObject? =
    try {
        Json.parseToJsonElement(answer) as? JsonObject
    } catch (_: SerializationException) {
        null
    }

private const val LogEnd: Int = 3_000
