package com.javiersc.penpot.gradle.plugin.internal.inspector

/** The components and the screens that the inspector says, with their links. */
internal object PenpotInspectedPieceCode {

    val Code: String =
        """
        |/** A piece of the design that is drawn by the generated code. */
        |internal sealed interface PenpotInspectedPiece
        |
        |/**
        | * A component: the [name] of its composable, its [group] in Penpot, and the addresses of its main
        | * in Penpot and of its story, null without Storybook.
        | */
        |internal data class PenpotInspectedComponent(
        |    val name: String,
        |    val group: String,
        |    val penpot: String,
        |    val storybook: String?,
        |) : PenpotInspectedPiece {
        |    /** The name and the address of each one of its links. */
        |    val links: List<Pair<String, String>>
        |        get() = listOfNotNull("Penpot" to penpot, storybook?.let { "Storybook" to it })
        |}
        |
        |/** A board of a screen, or of an overlay, at its [width], as `wide`, and its address in Penpot. */
        |internal data class PenpotInspectedScreen(
        |    val name: String,
        |    val width: String,
        |    val isOverlay: Boolean,
        |    val penpot: String,
        |) : PenpotInspectedPiece {
        |    /** The name and the address of each one of its links. */
        |    val links: List<Pair<String, String>>
        |        get() = listOf("Penpot" to penpot)
        |}
        |"""
            .trimMargin()
}
