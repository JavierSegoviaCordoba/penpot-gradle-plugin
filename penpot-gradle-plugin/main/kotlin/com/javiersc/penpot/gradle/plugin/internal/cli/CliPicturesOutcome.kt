package com.javiersc.penpot.gradle.plugin.internal.cli

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What `penpot-cli picture` paints. */
@Serializable
internal sealed interface CliPicturesOutcome {

    @Serializable
    @SerialName("complete")
    data class Complete(val pictures: List<CliPicture>) : CliPicturesOutcome

    /** Some picture isn't as the design is, so nothing can be compared with it. */
    @Serializable
    @SerialName("partial")
    data class Partial(val problems: List<CliPictureProblem>) : CliPicturesOutcome

    @Serializable @SerialName("failed") data class Failed(val error: CliError) : CliPicturesOutcome
}

@Serializable
internal data class CliPicture(
    val board: CliBoard,
    val path: String,
    val layers: List<CliPictureLayer>,
)

@Serializable internal data class CliBoard(val id: String, val name: String)

/** The box of a layer, in pixels of its picture. */
@Serializable
internal data class CliPictureLayer(
    val name: String,
    val type: String,
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double,
    /** The words of a text, empty in the other layers. */
    val text: String,
)

/** Why a picture isn't whole. */
@Serializable
internal sealed interface CliPictureProblem {

    @Serializable
    @SerialName("token-without-value")
    data class TokenWithoutValue(val token: String, val why: String) : CliPictureProblem

    @Serializable
    @SerialName("not-painted")
    data class NotPainted(val board: CliBoard, val why: String) : CliPictureProblem
}

internal val CliPictureProblem.text: String
    get() =
        when (this) {
            is CliPictureProblem.TokenWithoutValue -> "the token `$token`: $why"
            is CliPictureProblem.NotPainted -> "the board `${board.name}`: $why"
        }
