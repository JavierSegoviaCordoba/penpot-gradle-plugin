package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * Where the design shows a row that scrolls: a row aligned to its end, whose layers are wider than
 * it, shows its last ones, as the tab of the page when it is the last tab. The app starts it there,
 * and it scrolls back to the first ones.
 */
internal object PenpotScrolledRow {

    /** The code of the state of the scroll of a row, at its end or at its start. */
    fun state(isAtEnd: Boolean): String =
        if (isAtEnd) "rememberScrollState(initial = Int.MAX_VALUE)" else "rememberScrollState()"

    /** The code of the state of the scroll of a row in a component, at its center. */
    const val CenteredState: String = "rememberCenteredScrollState()"

    /** The function of [CenteredState]: the end of the row is only known once it is laid out. */
    val Centered: String =
        """
        |/** The state of the scroll of a row that starts showing its center. */
        |@Composable
        |private fun rememberCenteredScrollState(): ScrollState {
        |    val state: ScrollState = rememberScrollState()
        |    LaunchedEffect(state) {
        |        val end: Int = snapshotFlow { state.maxValue }.first { it in 1 until Int.MAX_VALUE }
        |        if (state.value == 0) state.scrollTo(end / 2)
        |    }
        |    return state
        |}
        |"""
            .trimMargin()

    val CenteredImports: List<String> =
        listOf(
            "androidx.compose.runtime.LaunchedEffect",
            "androidx.compose.runtime.snapshotFlow",
            "kotlinx.coroutines.flow.first",
        )

    /** If the design shows the end of the [row], as its layers don't fit in it. */
    fun isAtEnd(row: JsonObject): Boolean {
        val isRow: Boolean =
            row.string("layout") == "flex" &&
                !row.string("layoutFlexDir").orEmpty().startsWith("column") &&
                row.string("layoutWrapType") != "wrap"
        if (!isRow || row.string("layoutJustifyContent") != "end") return false
        if (row.string("layoutItemHSizing") == "auto") return false
        val width: Double = row.double("width") ?: return false
        val layers: List<JsonObject> =
            row.objects("children").filter {
                it.flag("absolute") != true && it.flag("hidden") != true
            }
        val gap: Double = row.child("layoutGap")?.double("columnGap") ?: 0.0
        val padding: Double =
            listOf("p2", "p4").sumOf { row.child("layoutPadding")?.double(it) ?: 0.0 }
        val content: Double =
            layers.sumOf { it.double("width") ?: 0.0 } + gap * (layers.size - 1) + padding
        return content - width > SizeTolerance
    }

    /**
     * If a [copy] of a component, or its main, shows the end of the row whose scroll is the
     * [parameter]: its root, a layer, or the board where a list doesn't fit.
     */
    fun isAtEnd(copy: JsonObject, parameter: PenpotComponentParameter): Boolean {
        val name: String = parameter.layer ?: return false
        val board: JsonObject = boardOf(copy, name) ?: return isAtEnd(copy)
        // The state of a list in a root that scrolls too is the one of the list
        return board.objects("children").any { it.string("name") == name && isAtEnd(it) } ||
            board !== copy && isAtEnd(board)
    }

    /** The board of the layer [name] in [board], null for a name that isn't inside it. */
    private fun boardOf(board: JsonObject, name: String): JsonObject? =
        if (board.objects("children").any { it.string("name") == name }) board
        else board.objects("children").firstNotNullOfOrNull { boardOf(it, name) }

    private const val SizeTolerance: Double = 0.5
}
