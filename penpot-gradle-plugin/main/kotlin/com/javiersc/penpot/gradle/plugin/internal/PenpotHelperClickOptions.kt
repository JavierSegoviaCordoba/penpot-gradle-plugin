package com.javiersc.penpot.gradle.plugin.internal

/** A parameter of a Compose modifier or composable that the generated one also takes. */
internal class ComposeOption(
    val name: String,
    val type: String,
    val default: String,
    val content: PenpotParameterContent,
    val doc: String,
)

/** The parameters of `combinedClickable`, but its role and its indication. */
internal val ClickOptions: List<ComposeOption> =
    listOf(
        ComposeOption(
            name = "onClickLabel",
            type = "String?",
            default = "null",
            content = PenpotParameterContent.Other,
            doc = "what a click does, for accessibility.",
        ),
        ComposeOption(
            name = "onLongClickLabel",
            type = "String?",
            default = "null",
            content = PenpotParameterContent.Other,
            doc = "what a long click does, for accessibility.",
        ),
        ComposeOption(
            name = "onLongClick",
            type = "(() -> Unit)?",
            default = "null",
            content = PenpotParameterContent.Callback,
            doc = "called on a long click.",
        ),
        ComposeOption(
            name = "onDoubleClick",
            type = "(() -> Unit)?",
            default = "null",
            content = PenpotParameterContent.Callback,
            doc = "called on a double click.",
        ),
        ComposeOption(
            name = "hapticFeedbackEnabled",
            type = "Boolean",
            default = "true",
            content = PenpotParameterContent.Other,
            doc = "if a long click vibrates.",
        ),
    )

/** The text field of a code, which its cells draw. */
internal val CodeField: String =
    """
    |/**
    | * A text field of up to [length] characters that [cells] draws, with whether it is focused. Its own
    | * text is there for the keyboard and the accessibility, but it isn't seen, and its cursor is always
    | * at the end.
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
    |    cells: @Composable (isFocused: Boolean) -> Unit,
    |) {
    |    val source: MutableInteractionSource =
    |        interactionSource ?: remember { MutableInteractionSource() }
    |    val isFocused: Boolean by source.collectIsFocusedAsState()
    |    BasicTextField(
    |        value = TextFieldValue(text = value, selection = TextRange(value.length)),
    |        onValueChange = { field ->
    |            val text: String = field.text.take(length)
    |            if (text != value) onValueChange(text)
    |        },
    |        modifier = modifier,
    |        enabled = enabled,
    |        readOnly = readOnly,
    |        keyboardOptions = keyboardOptions,
    |        keyboardActions = keyboardActions,
    |        singleLine = true,
    |        interactionSource = source,
    |    ) { innerTextField ->
    |        Box(propagateMinConstraints = true) {
    |            cells(isFocused)
    |            Box(modifier = Modifier.matchParentSize().alpha(0f)) { innerTextField() }
    |        }
    |    }
    |}
    |"""
        .trimMargin()

/** The [CodeField] of a design with a cursor in its active cell. */
internal val CodeFieldWithCursor: String =
    CodeField.changing(
            "with whether it is focused. Its own\n",
            "with whether it is focused and its cursor is shown. Its own\n",
        )
        .changing(
            "cells: @Composable (isFocused: Boolean) -> Unit",
            "cells: @Composable (isFocused: Boolean, isCursorShown: Boolean) -> Unit",
        )
        .changing(
            "    BasicTextField(\n",
            """
            |    val isCursorShown: Boolean =
            |        isCursorShown(value, isFocused && !readOnly && value.length < length)
            |    BasicTextField(
            |"""
                .trimMargin(),
        )
        .changing("cells(isFocused)", "cells(isFocused, isCursorShown)") +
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
