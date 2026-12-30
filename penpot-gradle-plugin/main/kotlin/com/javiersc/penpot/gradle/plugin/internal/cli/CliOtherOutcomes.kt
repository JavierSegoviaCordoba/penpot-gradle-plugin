package com.javiersc.penpot.gradle.plugin.internal.cli

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How `penpot-cli fonts` ends, which writes nothing in Penpot. */
@Serializable
internal sealed interface CliFontsOutcome {

    @Serializable @SerialName("done") data class Done(val said: List<String>) : CliFontsOutcome

    @Serializable @SerialName("failed") data class Failed(val error: CliError) : CliFontsOutcome
}

/** What `penpot-cli version` says. */
@Serializable
internal sealed interface CliVersionOutcome {

    @Serializable
    @SerialName("complete")
    data class Complete(val version: String) : CliVersionOutcome

    @Serializable @SerialName("failed") data class Failed(val error: CliError) : CliVersionOutcome
}
