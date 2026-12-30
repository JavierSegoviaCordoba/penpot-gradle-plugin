package com.javiersc.penpot.gradle.plugin.internal

/** What a [codeField] whose cells are chosen needs, on top of [CodeFieldImports]. */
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

/**
 * The cells of a [codeField] with a chosen one: the one that is pressed or reached with the arrows,
 * whose character is replaced by the next one that is typed.
 */
internal val ChosenCodeCells: CodeFieldCells =
    CodeFieldCells(
        doc =
            ". The character at\n * the chosen position, which a press on a cell and the arrows " +
                "move, is replaced by the next one.",
        takes = ", position: Int,\n        choose: (Int) -> Unit",
        state =
            """
            |    var chosen: Int? by remember { mutableStateOf(null) }
            |    val last: Int = minOf(value.length, length - 1).coerceAtLeast(0)
            |    val position: Int = (chosen ?: value.length).coerceIn(0, last)
            |"""
                .trimMargin(),
        selection =
            """
            |
            |            if (position < value.length) TextRange(position, position + 1)
            |            else TextRange(value.length)
            """
                .trimMargin(),
        change =
            """
            |{
            |                chosen = field.selection.end
            |                onValueChange(text)
            |            }
            """
                .trimMargin(),
        modifier =
            """
            |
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
            |            }
            """
                .trimMargin(),
        content = { given ->
            "            // Over the invisible text, so that a press reaches the cells\n" +
                "$OwnText\n" +
                "            cells($given, position) { chosen = it }"
        },
        helper = ChoosesCell,
    )
