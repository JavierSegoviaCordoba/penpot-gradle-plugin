package com.javiersc.penpot.gradle.plugin.internal

/**
 * The keyboard of a text field, from its marks: the components and the screens write it the same,
 * so a copy whose marks change it passes the one that its component would have with them.
 */
internal object PenpotKeyboard {

    const val ImeActionImport: String = "androidx.compose.ui.text.input.ImeAction"
    const val KeyboardTypeImport: String = "androidx.compose.ui.text.input.KeyboardType"
    const val KeyboardOptionsImport: String = "androidx.compose.foundation.text.KeyboardOptions"
    const val KeyboardActionsImport: String = "androidx.compose.foundation.text.KeyboardActions"

    /** The code of a value and the imports that it needs. */
    data class Code(val code: String, val imports: Set<String> = emptySet())

    /**
     * The action key of the keyboard of a [field] whose Enter does [enter]: `Next` moves the focus,
     * `Done` submits, or `Search` in a search field; null keeps the one of the platform.
     */
    fun imeAction(field: PenpotTextField?, enter: PenpotEnter?): String? =
        when (enter) {
            PenpotEnter.Next -> "Next"
            PenpotEnter.Submit -> if (field == PenpotTextField.Search) "Search" else "Done"
            null -> if (field == PenpotTextField.Search) "Search" else null
        }

    /**
     * The `KeyboardOptions` of a [field] whose Enter does [enter], as `KeyboardOptions(keyboardType
     * = KeyboardType.Password, imeAction = ImeAction.Done)`.
     */
    fun options(field: PenpotTextField?, enter: PenpotEnter?): Code {
        val arguments: MutableList<String> = mutableListOf()
        val imports: MutableSet<String> = mutableSetOf()
        if (field == PenpotTextField.Password) {
            arguments += "keyboardType = KeyboardType.Password"
            imports += KeyboardTypeImport
        }
        imeAction(field, enter)?.let {
            arguments += "imeAction = ImeAction.$it"
            imports += ImeActionImport
        }
        return if (arguments.isEmpty()) Code("KeyboardOptions.Default")
        else Code("KeyboardOptions(${arguments.joinToString()})", imports)
    }

    /**
     * The `KeyboardActions` that run [submit] when Enter submits a [field], as `KeyboardActions(
     * onDone = { onExportClick() })`.
     */
    fun submit(field: PenpotTextField?, submit: String): Code {
        val action: String = imeAction(field, PenpotEnter.Submit).orEmpty()
        return Code("KeyboardActions(on$action = { $submit })", setOf(KeyboardActionsImport))
    }

    /** The parameters of a field whose keys step its number, with `increment` or `decrement`. */
    const val MinValueParameter: String = "minValue"
    const val MaxValueParameter: String = "maxValue"

    /** The bounds of a number that its keys step, unless its caller gives others. */
    const val MinValue: String = "0"
    const val MaxValue: String = "Int.MAX_VALUE"

    /** The callbacks of a field whose keys submit or dismiss. */
    const val SubmitParameter: String = "onSubmit"
    const val DismissParameter: String = "onDismiss"

    /** The `FocusManager` that the keys that move the focus use. */
    const val FocusManager: String = "focusManager"

    val FocusManagerImports: Set<String> =
        setOf(
            "androidx.compose.ui.focus.FocusManager",
            "androidx.compose.ui.platform.LocalFocusManager",
        )

    /** The line that reads the [FocusManager], at the start of a composable. */
    const val FocusManagerLine: String =
        "    val $FocusManager: FocusManager = LocalFocusManager.current\n"

    /** What a field needs from its caller for an action, as the bounds of its number. */
    data class Field(
        val value: String,
        val onValueChange: String,
        val minValue: String,
        val maxValue: String,
        val submit: String,
        val dismiss: String,
    )

    /**
     * The code of an [action] of a key in a [field], as `onValueChange(((value.toIntOrNull() ?:
     * 0) + 1).coerceIn(minValue, maxValue).toString())`, and the imports it needs.
     */
    fun action(action: PenpotKeyAction, field: Field): Code =
        when (action) {
            PenpotKeyAction.Increment,
            PenpotKeyAction.Decrement -> {
                val sign: String = if (action == PenpotKeyAction.Increment) "+" else "-"
                Code(
                    "${field.onValueChange}(((${field.value}.toIntOrNull() ?: 0) $sign 1)" +
                        ".coerceIn(${field.minValue}, ${field.maxValue}).toString())"
                )
            }
            PenpotKeyAction.Next,
            PenpotKeyAction.Previous ->
                Code(
                    "$FocusManager.moveFocus(FocusDirection.${action.name})",
                    setOf("androidx.compose.ui.focus.FocusDirection"),
                )
            PenpotKeyAction.Submit -> Code(field.submit)
            PenpotKeyAction.Dismiss -> Code(field.dismiss)
        }

    /** The helper of the generated files that runs the action of a key, `Modifier.onKey`. */
    val OnKey: String =
        """
        |/**
        | * Runs [action] when [key] is pressed, with Shift if [shift], while this layer or one inside it
        | * has the focus, as a `@key` mark says.
        | */
        |private fun Modifier.onKey(key: Key, shift: Boolean = false, action: () -> Unit): Modifier =
        |    onPreviewKeyEvent { event ->
        |        val pressed: Boolean =
        |            event.type == KeyEventType.KeyDown && event.key == key && event.isShiftPressed == shift
        |        if (pressed) action()
        |        pressed
        |    }
        |"""
            .trimMargin()

    val OnKeyImports: Set<String> =
        setOf(
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.input.key.Key",
            "androidx.compose.ui.input.key.KeyEventType",
            "androidx.compose.ui.input.key.isShiftPressed",
            "androidx.compose.ui.input.key.key",
            "androidx.compose.ui.input.key.onPreviewKeyEvent",
            "androidx.compose.ui.input.key.type",
        )

    /** The import of `focusProperties`, with which the focus skips a layer. */
    const val FocusPropertiesImport: String = "androidx.compose.ui.focus.focusProperties"

    /** The modifier with which the focus skips a layer, as `@not-focusable` says. */
    const val NotFocusable: String = "focusProperties { canFocus = false }"
}
