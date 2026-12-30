package com.javiersc.penpot.gradle.plugin.internal

/**
 * The text field of a component that is a field: Compose's one, with its cursor at the end when a
 * click on its text doesn't give it the focus, or all of its text selected with `selectOnFocus`;
 * and as high empty as with a text.
 */
internal val SelectableTextField: String =
    """
    |/**
    | * A `BasicTextField` whose cursor is at the end when it gets the focus without a click on its
    | * text, as from the code, from the keyboard or from its padding, and after its caller changes
    | * [value] while it is there.
    | *
    | * With [selectOnFocus] it selects all of its text then, and keeps
    | * it selected while its caller changes [value], so typing replaces it. The click that gives it
    | * the focus selects all of it too, and the next one places the cursor; dragging from the first
    | * one selects a part, as usual.
    | *
    | * Its caller can give back what is typed later, as from the background: what it still shows of
    | * before the last key is not a change of its own, so no key is lost. What it doesn't take goes
    | * after half a second.
    | *
    | * A keyboard of numbers, decimals or phones takes only what it writes, also of what is pasted.
    | */
    |@Composable
    |private fun SelectableTextField(
    |    value: String,
    |    onValueChange: (String) -> Unit,
    |    selectOnFocus: Boolean,
    |    textStyle: TextStyle,
    |    enabled: Boolean,
    |    readOnly: Boolean,
    |    keyboardOptions: KeyboardOptions,
    |    keyboardActions: KeyboardActions,
    |    singleLine: Boolean,
    |    visualTransformation: VisualTransformation,
    |    interactionSource: MutableInteractionSource?,
    |    cursorBrush: Brush,
    |    modifier: Modifier = Modifier,
    |    decorationBox: @Composable (innerTextField: @Composable () -> Unit) -> Unit = { it() },
    |) {
    |    var state: TextFieldValue by remember {
    |        mutableStateOf(TextFieldValue(value))
    |    }
    |    var isFocused: Boolean by remember { mutableStateOf(false) }
    |    var isFocusClick: Boolean by remember { mutableStateOf(false) }
    |    // What was in the field before the last keys: the caller may still give it back
    |    var late: Set<String> by remember { mutableStateOf(emptySet()) }
    |    LaunchedEffect(state.text, value) {
    |        delay(500)
    |        late = emptySet()
    |    }
    |    val field: TextFieldValue =
    |        when {
    |            state.text == value -> state
    |            isFocused && value in late -> state
    |            isFocused && selectOnFocus -> TextFieldValue(value, TextRange(0, value.length))
    |            !isFocused -> TextFieldValue(value)
    |            state.selection.end == state.text.length ->
    |                state.copy(text = value, selection = TextRange(value.length))
    |            else -> state.copy(text = value)
    |        }
    |    SideEffect { if (field != state) state = field }
    |    BasicTextField(
    |        value = field,
    |        onValueChange = { typed ->
    |            val new: TextFieldValue = takenInput(field, typed, keyboardOptions.keyboardType)
    |            if (new.text != field.text) {
    |                late = late + field.text + value
    |                isFocusClick = false
    |            }
    |            state =
    |                if (selectOnFocus && isFocusClick && new.text == field.text) {
    |                    new.copy(selection = TextRange(0, new.text.length))
    |                } else {
    |                    new
    |                }
    |            if (new.text != value) onValueChange(new.text)
    |        },
    |        modifier =
    |            modifier
    |                .onFocusChanged { focus ->
    |                    if (focus.isFocused && !isFocused && (selectOnFocus || !isFocusClick)) {
    |                        val end: Int = field.text.length
    |                        state = field.copy(selection = TextRange(if (selectOnFocus) 0 else end, end))
    |                    }
    |                    // Without the focus, a text longer than its field shows its start
    |                    if (!focus.isFocused && isFocused && field.selection.collapsed) {
    |                        state = field.copy(selection = TextRange.Zero)
    |                    }
    |                    isFocused = focus.isFocused
    |                }
    |                .pointerInput(Unit) {
    |                    while (true) {
    |                        awaitPointerEventScope {
    |                            val down = awaitFirstDown(false, PointerEventPass.Initial)
    |                            isFocusClick = !isFocused
    |                            do {
    |                                val event = awaitPointerEvent(PointerEventPass.Initial)
    |                                val moved = event.changes.any {
    |                                    (it.position - down.position).getDistance() > viewConfiguration.touchSlop
    |                                }
    |                                if (moved) isFocusClick = false
    |                            } while (event.changes.any { it.pressed })
    |                        }
    |                        // The field places its cursor after this, in the same event
    |                        withFrameNanos {}
    |                        isFocusClick = false
    |                    }
    |                },
    |        enabled = enabled,
    |        readOnly = readOnly,
    |        // A field cuts its text at the height of its line, as the end of a `g` in a low one
    |        textStyle =
    |            if (singleLine) textStyle.copy(lineHeight = TextUnit.Unspecified) else textStyle,
    |        keyboardOptions = keyboardOptions,
    |        keyboardActions = keyboardActions,
    |        singleLine = singleLine,
    |        visualTransformation = visualTransformation,
    |        interactionSource = interactionSource,
    |        cursorBrush = cursorBrush,
    |        decorationBox = { innerTextField ->
    |            decorationBox { if (singleLine) TextLine(textStyle, innerTextField) else innerTextField() }
    |        },
    |    )
    |}
    |
    |/** The [text] of a field of one line, in the middle of a line of [style]: Compose makes it higher. */
    |@Composable
    |private fun TextLine(style: TextStyle, text: @Composable () -> Unit) {
    |    Layout(content = text) { measurables, constraints ->
    |        val lineHeight: Float =
    |            when {
    |                style.lineHeight.isSp -> style.lineHeight.toPx()
    |                style.lineHeight.isEm && style.fontSize.isSp ->
    |                    style.lineHeight.value * style.fontSize.toPx()
    |                else -> 0f
    |            }
    |        // The rounding of a line, as 15.9999, isn't another pixel
    |        val height: Int = ceil(lineHeight - 0.01f).toInt()
    |        val isLine: Boolean = height > 0 && height in constraints.minHeight..constraints.maxHeight
    |        val placeable: Placeable =
    |            measurables
    |                .first()
    |                .measure(
    |                    if (isLine) constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
    |                    else constraints
    |                )
    |        layout(placeable.width, if (isLine) height else placeable.height) {
    |            placeable.place(0, if (isLine) (height - placeable.height) / 2 else 0)
    |        }
    |    }
    |}
    |"""
        .trimMargin()

internal val SelectableTextFieldImports: List<String> =
    listOf(
        "androidx.compose.foundation.gestures.awaitFirstDown",
        "androidx.compose.ui.input.pointer.PointerEventPass",
        "androidx.compose.ui.input.pointer.pointerInput",
        "androidx.compose.runtime.withFrameNanos",
        "androidx.compose.ui.layout.Layout",
        "androidx.compose.ui.layout.Placeable",
        "androidx.compose.ui.unit.Constraints",
        "kotlin.math.ceil",
        "kotlinx.coroutines.delay",
        "androidx.compose.foundation.interaction.MutableInteractionSource",
        "androidx.compose.foundation.text.BasicTextField",
        "androidx.compose.foundation.text.KeyboardActions",
        "androidx.compose.foundation.text.KeyboardOptions",
        "androidx.compose.runtime.Composable",
        "androidx.compose.runtime.LaunchedEffect",
        "androidx.compose.runtime.SideEffect",
        "androidx.compose.runtime.getValue",
        "androidx.compose.runtime.mutableStateOf",
        "androidx.compose.runtime.remember",
        "androidx.compose.runtime.setValue",
        "androidx.compose.ui.Modifier",
        "androidx.compose.ui.focus.onFocusChanged",
        "androidx.compose.ui.graphics.Brush",
        "androidx.compose.ui.text.TextRange",
        "androidx.compose.ui.text.TextStyle",
        "androidx.compose.ui.text.input.TextFieldValue",
        "androidx.compose.ui.text.input.VisualTransformation",
        "androidx.compose.ui.unit.TextUnit",
    )
