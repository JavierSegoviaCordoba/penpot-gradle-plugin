package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * The modifiers that run what the keys of the `@key` marks in the name of a copy do, as
 * `onKey(Key.DirectionUp) { … }`: they run before the ones of its component, with the [values] of
 * its parameters, as its `value`.
 */
internal fun PenpotScreenWriter.keyModifiers(
    marks: ScreenCopyBehavior,
    values: Map<String, String>,
    path: List<String>,
    where: String,
): List<String> {
    if (marks.keys.isEmpty()) return emptyList()
    val actions: Set<PenpotKeyAction> = marks.keys.map { it.action }.toSet()
    val steps: Boolean =
        PenpotKeyAction.Increment in actions || PenpotKeyAction.Decrement in actions
    val value: String? = values[FieldValueParameter]
    val onValueChange: String? = values[FieldChangeParameter]
    if (steps && (value == null || onValueChange == null)) {
        problem(
            PenpotScreenRule.Marks,
            "$where steps its number with its keys, but its component has no `$FieldValueParameter` that it draws: mark a field with a `value` text as `@text-field`",
        )
        return emptyList()
    }
    val dismiss: String? =
        if (PenpotKeyAction.Dismiss !in actions) null
        else placeholder(ScreenLeaf(path, PenpotKeyboard.DismissParameter, "() -> Unit", "{}"))
    if (PenpotKeyAction.Submit in actions) submitFields += where
    if (PenpotKeyAction.Next in actions || PenpotKeyAction.Previous in actions) {
        usesFocusManager = true
    }
    val field =
        PenpotKeyboard.Field(
            value = value.orEmpty(),
            onValueChange = onValueChange.orEmpty(),
            minValue = values[PenpotKeyboard.MinValueParameter] ?: PenpotKeyboard.MinValue,
            maxValue = values[PenpotKeyboard.MaxValueParameter] ?: PenpotKeyboard.MaxValue,
            submit = SubmitClick,
            dismiss = "$dismiss()",
        )
    return marks.keys.map { binding ->
        val action: PenpotKeyboard.Code = PenpotKeyboard.action(binding.action, field)
        imports += action.imports
        val shift: String = if (binding.key.shift) ", shift = true" else ""
        "onKey(${binding.key.code}$shift) { ${action.code} }"
    }
}

/** The modifier of a copy that turns, as `@spin` says. */
internal fun PenpotScreenWriter.spin(): String {
    usesSpin = true
    imports += PenpotSpin.SpinImports
    return PenpotSpin.Modifier
}

/**
 * What the marks of a copy say, the ones of its main and the ones in its name over them, as
 * `status @text-field: multiline`: a field whose text wraps, of a component whose text has one
 * line. [inherited] is the `@enter` of the password whose slot it is drawn in. Null with a problem
 * if its component can't do what they say.
 */
internal fun PenpotScreenWriter.copyMarks(
    node: JsonObject,
    api: PenpotComponentApi,
    where: String,
    path: List<String>,
    passed: List<String>,
    inherited: PenpotEnter?,
): ScreenCopyBehavior {
    val main: PenpotMarks = api.marks
    val own: PenpotMarks = PenpotMarks.ofCopy(node.strings("marks"), generator.customMarks)
    val component: String = api.penpotName
    val arguments: MutableMap<String, String> = linkedMapOf()
    val modifiers: MutableList<String> = mutableListOf()
    /** If the component takes [name], so the copy can pass another value. */
    fun takes(name: String, mark: String): Boolean {
        if (name in passed || api.parameters.any { it.name == name && it.hasDefault }) {
            return true
        }
        problem(
            PenpotScreenRule.Marks,
            "$where has `$mark` in its name, but `$component` has no `$name` parameter: mark the component, or remove the mark from the copy",
        )
        return false
    }
    val ownField: PenpotTextField? = own.textField
    val mainField: PenpotTextField? = main.textField
    val field: PenpotTextField? = ownField ?: mainField
    // `@clickable` alone says nothing else of a component that is a button already
    val isSame: Boolean =
        own.clickable == PenpotClickable.Plain && main.clickable == PenpotClickable.Button
    val clickable: PenpotClickable? = own.clickable?.takeUnless { isSame } ?: main.clickable
    val isButton: Boolean = clickable == PenpotClickable.Button
    val enter: PenpotEnter? = own.enter ?: inherited ?: main.enter
    // The text of the field of the copy, as one that wraps or a password
    if (ownField != null && ownField != mainField) {
        val mark: String = written(PenpotMarks.TextField, ownField.value)
        val fixed: Set<PenpotTextField> = setOf(PenpotTextField.Code, PenpotTextField.Password)
        when {
            mainField == null ->
                problem(
                    PenpotScreenRule.Marks,
                    "$where has `$mark` in its name, but `$component` isn't a text field: mark the component as `${written(PenpotMarks.TextField, null)}`, or remove the mark from the copy",
                )
            mainField in fixed || ownField == PenpotTextField.Code ->
                problem(
                    PenpotScreenRule.Marks,
                    "$where has `$mark` in its name, but `$component` is `${written(PenpotMarks.TextField, mainField.value)}`, whose field a copy can't change: use a component marked as `$mark`, or remove the mark from the copy",
                )
            else -> {
                val wraps: Boolean = ownField == PenpotTextField.Multiline
                if (wraps != (mainField == PenpotTextField.Multiline)) {
                    if (takes(SingleLineParameter, mark)) {
                        arguments[SingleLineParameter] = "${!wraps}"
                    }
                }
                if (ownField == PenpotTextField.Password) {
                    if (takes(VisualTransformationParameter, mark)) {
                        imports += PasswordTransformationImport
                        arguments[VisualTransformationParameter] = "PasswordVisualTransformation()"
                    }
                }
            }
        }
    }
    // What Enter does: it moves the focus or clicks the button of the board
    if (own.enter != null) {
        val mark: String = written(PenpotMarks.Enter, own.enter.value)
        when {
            isButton && own.enter != PenpotEnter.Submit ->
                problem(
                    PenpotScreenRule.Marks,
                    "$where has `$mark` in its name, but it is a button: write `${written(PenpotMarks.Enter, PenpotEnter.Submit.value)}` for the button that Enter clicks, or remove it",
                )
            field == null && !isButton ->
                problem(
                    PenpotScreenRule.Marks,
                    "$where has `$mark` in its name, but `$component` isn't a text field nor a button: Enter is a key of a text field, so remove the mark from the copy",
                )
        }
    }
    val keyboardChanges: Boolean =
        own.enter != null || inherited != null || (ownField != null && ownField != mainField)
    if (field == PenpotTextField.Multiline && enter != null && keyboardChanges) {
        problem(
            PenpotScreenRule.Marks,
            "$where has `${written(PenpotMarks.Enter, enter.value)}` and its text has several lines, where Enter writes a new line: remove the mark from the copy",
        )
    }
    var slotEnter: PenpotEnter? = null
    if (field != null && !isButton && field != PenpotTextField.Multiline) {
        val hasKeyboard: Boolean =
            KeyboardOptionsParameter in passed ||
                api.parameters.any { it.name == KeyboardOptionsParameter }
        val submits: Boolean = enter == PenpotEnter.Submit
        when {
            // A password whose field is a copy in its slot gives it its marks
            !hasKeyboard && mainField == PenpotTextField.Password ->
                if (keyboardChanges || submits) slotEnter = enter
            !hasKeyboard && (keyboardChanges || submits) ->
                problem(
                    PenpotScreenRule.Marks,
                    "$where has `${written(PenpotMarks.Enter, enter?.value)}`, but `$component` has no `$KeyboardOptionsParameter` parameter: mark its field as `${written(PenpotMarks.TextField, null)}`",
                )
            else -> {
                if (keyboardChanges) {
                    val action: String? = PenpotKeyboard.imeAction(field, enter)
                    if (KeyboardOptionsParameter in passed) {
                        if (action != null) {
                            imports += PenpotKeyboard.ImeActionImport
                            arguments[KeyboardOptionsParameter] =
                                "$KeyboardOptionsParameter.copy(imeAction = ImeAction.$action)"
                        }
                    } else {
                        // Only another keyboard than the one of the component
                        val options: PenpotKeyboard.Code = PenpotKeyboard.options(field, enter)
                        if (options != PenpotKeyboard.options(mainField, main.enter)) {
                            imports += options.imports
                            imports += PenpotKeyboard.KeyboardOptionsImport
                            arguments[KeyboardOptionsParameter] = options.code
                        }
                    }
                }
                if (submits) {
                    val actions: PenpotKeyboard.Code = PenpotKeyboard.submit(field, SubmitClick)
                    if (
                        takes(
                            KeyboardActionsParameter,
                            written(PenpotMarks.Enter, PenpotEnter.Submit.value),
                        )
                    ) {
                        imports += actions.imports
                        arguments[KeyboardActionsParameter] = actions.code
                        submitFields += where
                    }
                }
            }
        }
    }
    // A copy clicked whole, of a component that isn't
    val ownClick: PenpotClickable? = ownClickable(node, api)
    if (ownClick != null && ownClick != main.clickable && !isSame) {
        val mark: String = written(PenpotMarks.Clickable, ownClick.value)
        when {
            main.clickable != null ->
                problem(
                    PenpotScreenRule.Marks,
                    "$where has `$mark` in its name, but `$component` is `${written(PenpotMarks.Clickable, main.clickable.value)}`, which a copy can't change: remove the mark from the copy",
                )
            // A field with a link isn't written in: it opens the screen where it is
            mainField != null && own.clickable == null -> {
                generator.notes.getOrPut(PenpotScreenNotes.FieldLinks, ::linkedSetOf) +=
                    "$label: $where"
                val click: String = clickOf(node, path)
                modifiers +=
                    ownClick(api, node.child("copy").orEmptyObject(), role = "", click = click)
                modifiers +=
                    "${PenpotClickEffects.over(generator.theme.removeSuffix("Theme"))}(onClick = $click)"
            }
            mainField != null ->
                problem(
                    PenpotScreenRule.Marks,
                    "$where has `$mark` in its name, but `$component` is a text field, which isn't clicked whole: remove the mark from the copy",
                )
            ownClick.isSelectable || ownClick.isToggleable ->
                problem(
                    PenpotScreenRule.Marks,
                    "$where has `$mark` in its name, but a copy can't draw the state of `$component`: mark the component as `$mark`, or the copy as `${written(PenpotMarks.Clickable, PenpotClickable.Button.value)}`",
                )
            else -> {
                val click: String = clickOf(node, path)
                val role: String =
                    ownClick.role?.let {
                        imports += "androidx.compose.ui.semantics.Role"
                        "role = Role.$it, "
                    } ?: ""
                modifiers += ownClick(api, node.child("copy").orEmptyObject(), role, click)
                if (isButton && literal == 0) {
                    submitButtons +=
                        ScreenSubmitButton(
                            where,
                            click,
                            isNullable = false,
                            isMarked = enter == PenpotEnter.Submit,
                        )
                }
            }
        }
    }
    // The most lines of its texts
    for (lines: PenpotLines in own.maxLines) {
        val mark: String = PenpotMarks.linesMark(lines.count, lines.layer)
        val parameter: PenpotComponentParameter? =
            api.parameters
                .filter { it.content == PenpotComponentParameter.Content.MaxLines }
                .let { limits ->
                    if (lines.layer == null) limits.singleOrNull()
                    else limits.firstOrNull { it.layer == lines.layer }
                }
        if (parameter != null) arguments[parameter.name] = "${lines.count}"
        else
            problem(
                PenpotScreenRule.Marks,
                "$where has `$mark` in its name, but `$component` ${if (lines.layer == null) "has no text, or several ones: name it" else "draws no text `${lines.layer}`: write the name of one of its texts"}, as `${PenpotMarks.linesMark(lines.count, "title")}`, or remove the mark from the copy",
            )
    }
    // Its field selects its text on focus
    if (own.selectOnFocus && !main.selectOnFocus) {
        val mark: String = written(PenpotMarks.SelectOnFocus, null)
        if (takes(SelectOnFocusParameter, mark)) arguments[SelectOnFocusParameter] = "true"
    }
    // The focus skips the content of its slots
    val notFocusableSlots: MutableSet<String> = mutableSetOf()
    own.notFocusable
        .filter { it !in main.notFocusable }
        .forEach { layer ->
            val isSlot: Boolean =
                api.parameters.any {
                    it.content == PenpotComponentParameter.Content.Slot && it.layer == layer
                }
            if (isSlot) notFocusableSlots += layer
            else
                problem(
                    PenpotScreenRule.Marks,
                    "$where has `${written(PenpotMarks.NotFocusable, layer)}` in its name, but `$component` has no copy `$layer` that the screen draws: mark the main of `$component` with it, or remove the mark from the copy",
                )
        }
    // What its keys do: the ones of its main are in its component
    if (own.keys.isNotEmpty()) {
        val mark: String = written(PenpotMarks.Key, own.keys.first().value)
        val enterKey: PenpotKeyBinding? = own.keys.firstOrNull { it.key == PenpotKey.Enter }
        when {
            field == null || field == PenpotTextField.Code ->
                problem(
                    PenpotScreenRule.Marks,
                    "$where has `$mark` in its name, but `$component` isn't a text field: the keys act while a field has the focus, so remove the mark from the copy",
                )
            enterKey != null && enter != null ->
                problem(
                    PenpotScreenRule.Marks,
                    "$where has `${written(PenpotMarks.Key, enterKey.value)}` and `${written(PenpotMarks.Enter, enter.value)}`: keep one",
                )
        }
    }
    // A key of its main submits the board
    if (api.parameters.any { it.name == PenpotKeyboard.SubmitParameter } && literal == 0) {
        arguments[PenpotKeyboard.SubmitParameter] = "{ $SubmitClick }"
        submitFields += where
    }
    // The copy that has the focus when the board opens
    if ((own.focus ?: main.focus) == PenpotFocus.Start) {
        if (literal > 0) {
            problem(
                PenpotScreenRule.Marks,
                "$where has `${written(PenpotMarks.Focus, PenpotFocus.Start.value)}` in an item of a list, which has many copies: mark a copy out of the list",
            )
        } else {
            startFocus += where
            imports += "androidx.compose.ui.focus.focusRequester"
            modifiers += "focusRequester($StartFocus)"
        }
    }
    // The copy scrolls in its place, of a component that doesn't scroll itself
    val scrolls: Boolean =
        own.scroll == PenpotScroll.Horizontal && main.scroll != PenpotScroll.Horizontal
    if (scrolls) {
        val mark: String = written(PenpotMarks.Scroll, PenpotScroll.Horizontal.value)
        val outer: String? = scrollingRow
        when {
            node.string("layoutItemHSizing") == "auto" ->
                problem(
                    PenpotScreenRule.Marks,
                    "$where has `$mark` in its name, but its width hugs its component, so it always fits: make it fill its parent or give it a sizing token",
                )
            outer != null ->
                problem(
                    PenpotScreenRule.Marks,
                    "$where has `$mark` in its name inside $outer, which scrolls horizontally too and gives it no width: scroll only one of them",
                )
            else -> modifiers += horizontalScroll()
        }
    }
    // Its text is hidden where its row has no room for it
    val collapsed: String? = own.collapse ?: main.collapse
    if (collapsed != null) {
        val mark: String = written(PenpotMarks.Collapse, collapsed)
        when {
            path.size > 1 || node in collapseLayers ->
                modifiers += "${PenpotCollapse.copy(collapsePrefix)}()"
            own.collapse != null ->
                problem(
                    PenpotScreenRule.Marks,
                    "$where has `$mark` in its name, but it isn't in a row with other layers, so its text always has room: put it in a row, or remove the mark",
                )
        }
    }
    // The component of a copy inside another one turns it
    if (own.spins && path.size == 1) modifiers += spin()
    return ScreenCopyBehavior(
        arguments = arguments,
        modifiers = modifiers,
        scrolls = scrolls,
        isButton = main.clickable == PenpotClickable.Button,
        submits = enter == PenpotEnter.Submit,
        slotEnter = slotEnter,
        keys = own.keys,
        notFocusableSlots = notFocusableSlots,
    )
}

/**
 * The [code] of the board, with the click of its button where Enter submits a field, and the focus
 * where it starts when the board opens, or a problem if the board doesn't say which button or which
 * copy.
 */
internal fun PenpotScreenWriter.keys(code: String): String {
    var keyed: String = code
    if (submitFields.isNotEmpty()) {
        val marked: List<ScreenSubmitButton> = submitButtons.filter { it.isMarked }
        val button: ScreenSubmitButton? =
            when {
                marked.size == 1 -> marked.single()
                marked.isEmpty() && submitButtons.size == 1 -> submitButtons.single()
                else -> null
            }
        val submit: String = written(PenpotMarks.Enter, PenpotEnter.Submit.value)
        val fields: String = submitFields.distinct().joinToString(" and ")
        when {
            button != null -> keyed = keyed.replace(SubmitClick, button.click)
            submitButtons.isEmpty() ->
                boardProblem(
                    PenpotScreenRule.Marks,
                    "$fields ${if (submitFields.size > 1) "have" else "has"} `$submit`, but the board has no copy of a `${written(PenpotMarks.Clickable, PenpotClickable.Button.value)}` that Enter clicks: add one, or write `${written(PenpotMarks.Enter, PenpotEnter.Next.value)}`",
                )
            else -> {
                val buttons: List<ScreenSubmitButton> = marked.ifEmpty { submitButtons }
                boardProblem(
                    PenpotScreenRule.Marks,
                    "$fields ${if (submitFields.size > 1) "have" else "has"} `$submit`, and the board has the buttons ${buttons.joinToString(" and ") { it.where }}: write `$submit` in the name of the one that Enter clicks only",
                )
            }
        }
    }
    // Without its button, Enter does nothing
    keyed = keyed.replace(SubmitClick, "Unit")
    if (startFocus.size > 1) {
        boardProblem(
            PenpotScreenRule.Marks,
            "${startFocus.joinToString(" and ")} have `${written(PenpotMarks.Focus, PenpotFocus.Start.value)}`, and the focus starts in one: keep it in one",
        )
    }
    if (usesFocusManager) {
        imports += PenpotKeyboard.FocusManagerImports
        keyed = PenpotKeyboard.FocusManagerLine + keyed
    }
    if (startFocus.isEmpty()) return keyed
    imports += "androidx.compose.runtime.LaunchedEffect"
    imports += "androidx.compose.runtime.remember"
    imports += "androidx.compose.ui.focus.FocusRequester"
    return "    val $StartFocus: FocusRequester = remember { FocusRequester() }\n" +
        "    // The focus starts in ${startFocus.first()} when the board opens\n" +
        "    LaunchedEffect($StartFocus) { $StartFocus.requestFocus() }\n" +
        keyed
}

internal fun PenpotScreenWriter.written(key: String, value: String?): String =
    PenpotMarks.mark(key, value)

/** The main of the variant of a [copy], null without it in the library. */
internal fun PenpotScreenWriter.mainOf(copy: JsonObject): JsonObject? =
    generator.mains[copy.string("component")].orEmpty().firstOrNull {
        it.child("copy")?.child("properties") == copy.child("properties")
    }

/**
 * The modifier of each item of the [list] of a copy, as `{ index -> when (index) { 0 ->
 * Modifier.weight(1f); else -> Modifier.width(SampleTheme.size.column) } }`, or null if they have
 * the ones of the component: the ones of its [main], for a parameter without them.
 */
internal fun PenpotScreenWriter.itemModifier(
    list: JsonObject?,
    parameter: PenpotComponentParameter,
    main: JsonObject?,
): String? {
    val widths: List<String> = list?.let(PenpotItemSizes::widths).orEmpty()
    val modifiers: List<String> = widths.map { width ->
        when (width) {
            PenpotItemSizes.Fill -> "Modifier.weight(1f)"
            PenpotItemSizes.Hug -> "Modifier"
            // The change of a width without a token is reported: see [overridden]
            PenpotItemSizes.Fixed -> return null
            else -> {
                imports += "androidx.compose.foundation.layout.width"
                val token: String =
                    token(width, "the width of the items of `${parameter.layer}`") ?: return null
                "Modifier.width($token)"
            }
        }
    }
    val usual: String =
        modifiers.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: return null
    if (modifiers.all { it == usual }) {
        // Without it the items keep the widths of the variant, as the ones that it hugs
        if (parameter.isNullable) {
            val designed: String =
                main?.let(PenpotItemSizes::widths)?.distinct()?.singleOrNull()?.takeUnless {
                    it == PenpotItemSizes.Fixed
                } ?: PenpotItemSizes.Hug
            if (widths.distinct().singleOrNull() == designed) return null
        }
        return "{ $usual }".takeIf { it != parameter.default }
    }
    val branches: List<String> =
        modifiers
            .withIndex()
            .filter { it.value != usual }
            .groupBy({ it.value }, { it.index })
            .map { (modifier, indexes) -> "${indexes.joinToString()} -> $modifier" }
    return "{ index -> when (index) { ${branches.joinToString("; ")}; else -> $usual } }"
}
