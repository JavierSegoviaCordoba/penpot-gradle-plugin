package com.javiersc.penpot.gradle.plugin.internal.cli

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A theme of the design, as `Dark` of `Mode`. The [group] of one without a group is empty. */
@Serializable internal data class CliTheme(val group: String, val name: String)

/** The themes that a picture is painted with. */
@Serializable
internal sealed interface CliCombination {

    /** A theme of each group. */
    @Serializable
    @SerialName("chosen")
    data class Chosen(val themes: List<CliTheme>) : CliCombination

    /** The ones that the file has on. */
    @Serializable @SerialName("as-saved") data object AsSaved : CliCombination
}
