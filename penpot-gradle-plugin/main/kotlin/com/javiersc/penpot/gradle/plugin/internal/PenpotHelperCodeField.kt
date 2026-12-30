package com.javiersc.penpot.gradle.plugin.internal

internal val CodeFieldImports: List<String> =
    listOf(
        "androidx.compose.foundation.interaction.MutableInteractionSource",
        "androidx.compose.foundation.interaction.collectIsFocusedAsState",
        "androidx.compose.foundation.layout.Box",
        "androidx.compose.foundation.text.BasicTextField",
        "androidx.compose.foundation.text.KeyboardActions",
        "androidx.compose.foundation.text.KeyboardOptions",
        "androidx.compose.runtime.Composable",
        "androidx.compose.runtime.getValue",
        "androidx.compose.runtime.remember",
        "androidx.compose.ui.Modifier",
        "androidx.compose.ui.draw.alpha",
        "androidx.compose.ui.text.TextRange",
        "androidx.compose.ui.text.input.TextFieldValue",
    )

/**
 * The text field of a code, which its cells draw, with the cursor of the active one if it
 * [hasCursor]. The [cells] say if one of them can be chosen.
 */
internal fun codeField(hasCursor: Boolean, cells: CodeFieldCells): String {
    val shown: String =
        if (hasCursor) "with whether it is focused and its cursor is shown"
        else "with whether it is focused"
    val takes: String =
        if (hasCursor) "isFocused: Boolean, isCursorShown: Boolean" else "isFocused: Boolean"
    val given: String = if (hasCursor) "isFocused, isCursorShown" else "isFocused"
    val cursor: String = if (hasCursor) CursorState else ""
    val field: String =
        """
        |/**
        | * A text field of up to [length] characters that [cells] draws, $shown. Its own
        | * text is there for the keyboard and the accessibility, but it isn't seen${cells.doc}
        | */
        |@Composable
        |private fun CodeField(
        |    value: String,
        |    onValueChange: (String) -> Unit,
        |    length: Int,
        |    enabled: Boolean,
        |    readOnly: Boolean,
        |    keyboardOptions: KeyboardOptions,
        |    keyboardActions: KeyboardActions,
        |    interactionSource: MutableInteractionSource?,
        |    modifier: Modifier = Modifier,
        |    cells: @Composable ($takes${cells.takes}) -> Unit,
        |) {
        |    val source: MutableInteractionSource =
        |        interactionSource ?: remember { MutableInteractionSource() }
        |    val isFocused: Boolean by source.collectIsFocusedAsState()
        |$cursor${cells.state}    BasicTextField(
        |        value = TextFieldValue(text = value, selection =${cells.selection}),
        |        onValueChange = { field ->
        |            val text: String = field.text.take(length)
        |            if (text != value) ${cells.change}
        |        },
        |        modifier =${cells.modifier},
        |        enabled = enabled,
        |        readOnly = readOnly,
        |        keyboardOptions = keyboardOptions,
        |        keyboardActions = keyboardActions,
        |        singleLine = true,
        |        interactionSource = source,
        |    ) { innerTextField ->
        |        Box(propagateMinConstraints = true) {
        |${cells.content(given)}
        |        }
        |    }
        |}
        |"""
            .trimMargin()
    return field + (if (hasCursor) IsCursorShown else "") + cells.helper
}

/**
 * What the text field of a code does with its cells, in each place of the code of [codeField] that
 * depends on it.
 */
internal class CodeFieldCells(
    /** The end of its documentation, about its cursor. */
    val doc: String,
    /** What its cells take, after if it is focused. */
    val takes: String,
    /** What it remembers. */
    val state: String,
    val selection: String,
    /** What it does with another text. */
    val change: String,
    val modifier: String,
    /** The cells and its own text, by the arguments that the cells are given. */
    val content: (given: String) -> String,
    /** The code that it needs after it. */
    val helper: String,
)

/** The cells of a [codeField] that are only written, one after another. */
internal val WrittenCodeCells: CodeFieldCells =
    CodeFieldCells(
        doc = ", and its cursor is always\n * at the end.",
        takes = "",
        state = "",
        selection = " TextRange(value.length)",
        change = "onValueChange(text)",
        modifier = " modifier",
        content = { given -> "            cells($given)\n$OwnText" },
        helper = "",
    )

/** The text of the field, which is there and isn't seen. */
internal const val OwnText: String =
    "            Box(modifier = Modifier.matchParentSize().alpha(0f)) { innerTextField() }"

private val CursorState: String =
    """
    |    val isCursorShown: Boolean =
    |        isCursorShown(value, isFocused && !readOnly && value.length < length)
    |"""
        .trimMargin()

private val IsCursorShown: String =
    """
    |
    |/**
    | * If the cursor after [value] is shown when [isActive]: as the one of Compose, it is for 500 ms
    | * and it isn't for another 500, from the start each time that [value] changes. It doesn't blink
    | * in a window without the focus, nor without [LocalCursorBlinkEnabled], as in a screenshot.
    | */
    |@Composable
    |private fun isCursorShown(value: String, isActive: Boolean): Boolean {
    |    val blinks: Boolean =
    |        isActive && LocalCursorBlinkEnabled.current && LocalWindowInfo.current.isWindowFocused
    |    var isShown: Boolean by remember(value, blinks) { mutableStateOf(true) }
    |    LaunchedEffect(value, blinks) {
    |        // A delay and not an animation, which would ask for every frame
    |        while (blinks) {
    |            delay(500)
    |            isShown = !isShown
    |        }
    |    }
    |    return isActive && isShown
    |}
    |"""
        .trimMargin()

internal val CodeCursorImports: List<String> =
    listOf(
        "androidx.compose.runtime.LaunchedEffect",
        "androidx.compose.runtime.mutableStateOf",
        "androidx.compose.runtime.setValue",
        "androidx.compose.ui.platform.LocalCursorBlinkEnabled",
        "androidx.compose.ui.platform.LocalWindowInfo",
        "kotlinx.coroutines.delay",
    )
