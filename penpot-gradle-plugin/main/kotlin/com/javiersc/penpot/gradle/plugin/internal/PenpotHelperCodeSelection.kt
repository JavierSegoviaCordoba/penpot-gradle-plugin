package com.javiersc.penpot.gradle.plugin.internal

/** What a [CodeField] whose cells are chosen needs, on top of [CodeFieldImports]. */
internal val CodeSelectionImports: List<String> =
    listOf(
        "androidx.compose.foundation.gestures.awaitEachGesture",
        "androidx.compose.foundation.gestures.awaitFirstDown",
        "androidx.compose.runtime.mutableStateOf",
        "androidx.compose.runtime.setValue",
        "androidx.compose.ui.input.key.Key",
        "androidx.compose.ui.input.key.KeyEventType",
        "androidx.compose.ui.input.key.key",
        "androidx.compose.ui.input.key.onPreviewKeyEvent",
        "androidx.compose.ui.input.key.type",
        "androidx.compose.ui.input.key.utf16CodePoint",
        "androidx.compose.ui.input.pointer.pointerInput",
    )

/**
 * The [field], a [CodeField] or a [CodeFieldWithCursor], with a chosen cell: the one that is
 * pressed or reached with the arrows, whose character is replaced by the next one that is typed.
 */
internal fun codeFieldWithSelection(field: String): String {
    val hasCursor: Boolean = field == CodeFieldWithCursor
    val arguments: String = if (hasCursor) "isFocused, isCursorShown" else "isFocused"
    return field
        .changing(
            "Its own\n * text is there for the keyboard and the accessibility, but it isn't seen, " +
                "and its cursor is always\n * at the end.",
            "Its own\n * text is there for the keyboard and the accessibility, but it isn't seen. The " +
                "character at\n * the chosen position, which a press on a cell and the arrows move, " +
                "is replaced by the next one.",
        )
        .changing(
            if (hasCursor) "isCursorShown: Boolean) -> Unit" else "isFocused: Boolean) -> Unit",
            (if (hasCursor) "isCursorShown: Boolean" else "isFocused: Boolean") +
                ", position: Int,\n        choose: (Int) -> Unit) -> Unit",
        )
        .changing(
            "    BasicTextField(\n",
            """
            |    var chosen: Int? by remember { mutableStateOf(null) }
            |    val last: Int = minOf(value.length, length - 1).coerceAtLeast(0)
            |    val position: Int = (chosen ?: value.length).coerceIn(0, last)
            |    BasicTextField(
            |"""
                .trimMargin(),
        )
        .changing(
            "selection = TextRange(value.length)),",
            "selection =\n" +
                "            if (position < value.length) TextRange(position, position + 1)\n" +
                "            else TextRange(value.length)),",
        )
        .changing(
            "if (text != value) onValueChange(text)",
            "if (text != value) {\n" +
                "                chosen = field.selection.end\n" +
                "                onValueChange(text)\n" +
                "            }",
        )
        .changing(
            "        modifier = modifier,\n",
            """
            |        modifier =
            |            modifier.onPreviewKeyEvent { event ->
            |                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            |                // The same character again changes no text, so it has to move on here
            |                if (value.getOrNull(position)?.code == event.utf16CodePoint) {
            |                    chosen = position + 1
            |                }
            |                when (event.key) {
            |                    Key.DirectionLeft -> chosen = (position - 1).coerceAtLeast(0)
            |                    Key.DirectionRight -> chosen = (position + 1).coerceAtMost(last)
            |                    else -> return@onPreviewKeyEvent false
            |                }
            |                true
            |            },
            |"""
                .trimMargin(),
        )
        .changing(
            "            cells($arguments)\n" +
                "            Box(modifier = Modifier.matchParentSize().alpha(0f)) { innerTextField() }\n",
            "            // Over the invisible text, so that a press reaches the cells\n" +
                "            Box(modifier = Modifier.matchParentSize().alpha(0f)) { innerTextField() }\n" +
                "            cells($arguments, position) { chosen = it }\n",
        ) + ChoosesCell
}

private val ChoosesCell: String =
    """
    |
    |/** A press chooses the cell at [index], and also reaches the text field, which takes the focus. */
    |private fun Modifier.choosesCell(index: Int, choose: (Int) -> Unit): Modifier =
    |    pointerInput(index) {
    |        awaitEachGesture {
    |            awaitFirstDown(requireUnconsumed = false)
    |            choose(index)
    |        }
    |    }
    |"""
        .trimMargin()
