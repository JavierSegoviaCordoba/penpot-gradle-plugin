package com.javiersc.penpot.gradle.plugin.internal.cli

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How a command that writes in Penpot ends. */
@Serializable
internal sealed interface CliWriteOutcome {

    /** It is written, and `penpot-cli undo` takes the [job] back. */
    @Serializable @SerialName("saved") data class Saved(val job: String) : CliWriteOutcome

    /** Some pieces are written and others aren't, which is only done if it is asked for. */
    @Serializable
    @SerialName("partly-saved")
    data class PartlySaved(val job: String, val leftOut: List<CliLeftOut>) : CliWriteOutcome

    /** The design was already so. */
    @Serializable @SerialName("nothing-to-change") data object NothingToChange : CliWriteOutcome

    /** Nothing is written, as it was only a test. */
    @Serializable @SerialName("dry-run") data object DryRun : CliWriteOutcome

    /** Nothing is written, as it was only a test, and Penpot wouldn't take it. */
    @Serializable
    @SerialName("would-be-refused")
    data class WouldBeRefused(val error: CliError) : CliWriteOutcome

    @Serializable
    @SerialName("nothing-written")
    data class NothingWritten(val error: CliError) : CliWriteOutcome

    @Serializable
    @SerialName("job-not-written")
    data class JobNotWritten(val job: String, val error: CliError) : CliWriteOutcome

    /** Every file is as it was. */
    @Serializable
    @SerialName("rolled-back")
    data class RolledBack(val job: String, val error: CliError) : CliWriteOutcome

    /** Some file isn't as it was. */
    @Serializable
    @SerialName("rollback-failed")
    data class RollbackFailed(val job: String, val error: CliError) : CliWriteOutcome

    /** Nobody knows if it is written. */
    @Serializable
    @SerialName("not-known")
    data class NotKnown(val error: CliError) : CliWriteOutcome
}

/** A piece that isn't written. */
@Serializable internal data class CliLeftOut(val piece: String, val why: String)

/**
 * Why nothing, or not all, is written as it was asked, with what to do then; null if it is written
 * or it was already so.
 */
internal val CliWriteOutcome.failure: String?
    get() =
        when (this) {
            is CliWriteOutcome.Saved,
            is CliWriteOutcome.NothingToChange -> null
            is CliWriteOutcome.PartlySaved ->
                "Only a part is written, in the job `$job`. What isn't:\n" +
                    leftOut.joinToString("\n") { "  - ${it.piece}: ${it.why}" }
            is CliWriteOutcome.DryRun -> "It was only a test: nothing is written"
            is CliWriteOutcome.WouldBeRefused -> "Nothing is written: ${error.text}"
            is CliWriteOutcome.NothingWritten -> "Nothing is written: ${error.text}"
            is CliWriteOutcome.JobNotWritten -> "Nothing is written: ${error.text}"
            is CliWriteOutcome.RolledBack -> "It failed, and every file is as it was: ${error.text}"
            is CliWriteOutcome.RollbackFailed ->
                "It failed, and some file is not as it was: ${error.text}\n" +
                    "`penpot-cli undo $job` takes back what is left of it"
            is CliWriteOutcome.NotKnown ->
                "It isn't known if it is written, look at the design: ${error.text}\n" +
                    "`penpot-cli history` lists what it wrote"
        }
