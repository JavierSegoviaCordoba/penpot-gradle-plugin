package com.javiersc.penpot.gradle.plugin.internal.cli

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What `penpot-cli fixes` finds. */
@Serializable
internal sealed interface CliFaultsOutcome {

    @Serializable
    @SerialName("complete")
    data class Complete(val faults: List<CliFault>) : CliFaultsOutcome

    /** Some file couldn't be looked at, so there can be more faults. */
    @Serializable
    @SerialName("partial")
    data class Partial(val faults: List<CliFault>, val notLooked: List<CliNotLooked>) :
        CliFaultsOutcome

    @Serializable @SerialName("failed") data class Failed(val error: CliError) : CliFaultsOutcome
}

@Serializable
internal data class CliFault(
    val id: String,
    val file: CliFile,
    val layer: CliLayerPath,
    val problem: String,
    val repair: CliRepair,
)

/** A layer, with the names of the ones that it is in, as `Button / Primary > label`. */
@Serializable internal data class CliLayerPath(val id: String, val path: String)

/** What can be done with a fault. */
@Serializable
internal sealed interface CliRepair {

    /** It has only one right answer. */
    @Serializable
    @SerialName("sure")
    data class Sure(val fix: String, val pictures: List<CliFaultPictures>) : CliRepair

    /** A person says if [fix] is right, so it is only written by its name. */
    @Serializable
    @SerialName("proposed")
    data class Proposed(val fix: String, val pictures: List<CliFaultPictures>) : CliRepair

    /** A person chooses one of the [options]. The [discarded] ones can't be written. */
    @Serializable
    @SerialName("choice")
    data class Choice(val options: List<Option>, val discarded: List<Discarded>) : CliRepair {

        @Serializable
        data class Option(val id: String, val fix: String, val pictures: List<CliFaultPictures>)

        @Serializable data class Discarded(val id: String, val fix: String, val why: String)
    }

    /** Penpot doesn't take the [fix]. */
    @Serializable
    @SerialName("impossible")
    data class Impossible(val fix: String, val why: String) : CliRepair

    /** A person has to fix it in Penpot. */
    @Serializable @SerialName("by-hand") data object ByHand : CliRepair
}

/** The paths of the pictures of a board without a fix and with it. */
@Serializable
internal data class CliFaultPictures(
    val combination: CliCombination,
    val before: String,
    val after: String,
)

/** The same repair with its pictures in other paths, which [move] gives. */
internal fun CliRepair.withPictures(move: (String) -> String): CliRepair {
    fun List<CliFaultPictures>.moved(): List<CliFaultPictures> = map {
        it.copy(before = move(it.before), after = move(it.after))
    }
    return when (this) {
        is CliRepair.Sure -> copy(pictures = pictures.moved())
        is CliRepair.Proposed -> copy(pictures = pictures.moved())
        is CliRepair.Choice ->
            copy(options = options.map { it.copy(pictures = it.pictures.moved()) })
        is CliRepair.Impossible,
        is CliRepair.ByHand -> this
    }
}
