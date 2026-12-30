package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * The modifiers that run what the keys of a copy do, as `onKey(Key.DirectionUp) { … }`: they run
 * before the ones of its component, with the [values] of its parameters, as its `value`.
 */
internal fun PenpotScreenWriter.keyModifiers(
    behavior: ScreenCopyBehavior,
    values: Map<String, String>,
    path: List<String>,
    where: String,
): List<String> {
    if (behavior.keys.isEmpty()) return emptyList()
    val actions: Set<PenpotKeyAction> = behavior.keys.map { it.action }.toSet()
    val steps: Boolean =
        PenpotKeyAction.Increment in actions || PenpotKeyAction.Decrement in actions
    val value: String? = values[FieldValueParameter]
    val onValueChange: String? = values[FieldChangeParameter]
    if (steps && (value == null || onValueChange == null)) {
        problem(
            PenpotScreenRule.Blueprint,
            "$where steps its number with its keys, but its component has no `$FieldValueParameter` that it draws: say `field` in a component with a `value` text",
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
    return behavior.keys.map { binding ->
        val action: PenpotKeyboard.Code = PenpotKeyboard.action(binding.action, field)
        imports += action.imports
        helpers += PenpotScreenHelper.Keys
        val shift: String = if (binding.key.shift) ", shift = true" else ""
        "onKey(${binding.key.code}$shift) { ${action.code} }"
    }
}

/** The modifier of a copy that turns, as the design says. */
internal fun PenpotScreenWriter.spin(): String {
    helpers += PenpotScreenHelper.Spin
    imports += PenpotSpin.SpinImports
    return PenpotSpin.Modifier
}

/**
 * What a copy does, as its component says and as it says itself over it: as a field whose text
 * wraps, of a component whose text has one line. [inherited] is what Enter does in the password
 * whose slot it is drawn in. What its component can't do is a problem.
 */
internal fun PenpotScreenWriter.copyBehavior(
    node: JsonObject,
    api: PenpotComponentApi,
    where: String,
    path: List<String>,
    passed: List<String>,
    inherited: PenpotEnter?,
): ScreenCopyBehavior {
    val main: PenpotFacts = api.facts
    val own: PenpotFacts = node.facts
    val component: String = api.penpotName
    val arguments: MutableMap<String, String> = linkedMapOf()
    val modifiers: MutableList<String> = mutableListOf()
    /** If the component takes [name], so the copy can pass another value. */
    fun takes(name: String, written: String): Boolean {
        if (name in passed || api.parameters.any { it.name == name && it.hasDefault }) {
            return true
        }
        problem(
            PenpotScreenRule.Blueprint,
            "$where has `$written`, but `$component` has no `$name` parameter: say it in the component, or take it out of the copy",
        )
        return false
    }
    val ownField: PenpotTextField? = own.textField
    val mainField: PenpotTextField? = main.textField
    val field: PenpotTextField? = ownField ?: mainField
    val clickable: PenpotClickable? = own.clickable ?: main.clickable
    val isButton: Boolean = clickable == PenpotClickable.Button
    val ownEnter: PenpotEnter? = own.enter
    val enter: PenpotEnter? = ownEnter ?: inherited ?: main.enter
    // The text of the field of the copy, as one that wraps or a password
    if (ownField != null && ownField != mainField) {
        val written: String = PenpotFact.Field(ownField).said
        val fixed: Set<PenpotTextField> = setOf(PenpotTextField.Code, PenpotTextField.Password)
        when {
            mainField == null ->
                problem(
                    PenpotScreenRule.Blueprint,
                    "$where has `$written`, but `$component` isn't a text field: say in the component `field`, or take it out of the copy",
                )
            mainField in fixed || ownField == PenpotTextField.Code ->
                problem(
                    PenpotScreenRule.Blueprint,
                    "$where has `$written`, but `$component` is `${PenpotFact.Field(mainField).said}`, whose field a copy can't change: use a component with `$written`, or take it out of the copy",
                )
            else -> {
                val wraps: Boolean = ownField == PenpotTextField.Multiline
                if (wraps != (mainField == PenpotTextField.Multiline)) {
                    if (takes(SingleLineParameter, written)) {
                        arguments[SingleLineParameter] = "${!wraps}"
                    }
                }
                if (ownField == PenpotTextField.Password) {
                    if (takes(VisualTransformationParameter, written)) {
                        imports += PasswordTransformationImport
                        arguments[VisualTransformationParameter] = "PasswordVisualTransformation()"
                    }
                }
            }
        }
    }
    // What Enter does: it moves the focus or clicks the button of the board
    if (ownEnter != null) {
        val written: String = PenpotFact.Enter(ownEnter).said
        when {
            isButton && ownEnter != PenpotEnter.Submit ->
                problem(
                    PenpotScreenRule.Blueprint,
                    "$where has `$written`, but it is a button: say `${PenpotFact.Enter(PenpotEnter.Submit).said}` for the button that Enter clicks, or remove it",
                )
            field == null && !isButton ->
                problem(
                    PenpotScreenRule.Blueprint,
                    "$where has `$written`, but `$component` isn't a text field nor a button: Enter is a key of a text field, so take it out of the copy",
                )
        }
    }
    val keyboardChanges: Boolean =
        own.enter != null || inherited != null || (ownField != null && ownField != mainField)
    if (field == PenpotTextField.Multiline && enter != null && keyboardChanges) {
        problem(
            PenpotScreenRule.Blueprint,
            "$where has `${PenpotFact.Enter(enter).said}` and its text has several lines, where Enter writes a new line: take it out of the copy",
        )
    }
    var slotEnter: PenpotEnter? = null
    if (field != null && !isButton && field != PenpotTextField.Multiline) {
        val hasKeyboard: Boolean =
            KeyboardOptionsParameter in passed ||
                api.parameters.any { it.name == KeyboardOptionsParameter }
        val submits: Boolean = enter == PenpotEnter.Submit
        when {
            // A password whose field is a copy in its slot gives it what it says
            !hasKeyboard && mainField == PenpotTextField.Password ->
                if (keyboardChanges || submits) slotEnter = enter
            !hasKeyboard && enter != null && (keyboardChanges || submits) ->
                problem(
                    PenpotScreenRule.Blueprint,
                    "$where has `${PenpotFact.Enter(enter).said}`, but `$component` has no `$KeyboardOptionsParameter` parameter: say in its field `field`",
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
                            PenpotFact.Enter(PenpotEnter.Submit).said,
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
    val mainClick: PenpotClickable? = main.clickable
    if (ownClick != null && ownClick != mainClick) {
        val written: String = PenpotFact.Click(ownClick).said
        when {
            mainClick != null ->
                problem(
                    PenpotScreenRule.Blueprint,
                    "$where has `$written`, but `$component` is `${PenpotFact.Click(mainClick).said}`, which a copy can't change: take it out of the copy",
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
                    PenpotScreenRule.Blueprint,
                    "$where has `$written`, but `$component` is a text field, which isn't clicked whole: take it out of the copy",
                )
            ownClick.isSelectable || ownClick.isToggleable ->
                problem(
                    PenpotScreenRule.Blueprint,
                    "$where has `$written`, but a copy can't draw the state of `$component`: say `$written` in the component, or in the copy `${PenpotFact.Click(PenpotClickable.Button).said}`",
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
                            isSaid = enter == PenpotEnter.Submit,
                        )
                }
            }
        }
    }
    // The most lines of its texts
    for (lines: PenpotFact.Lines in own.lines) {
        val written: String = lines.said
        val parameter: PenpotComponentParameter? =
            api.parameters
                .filter { it.content is PenpotParameterContent.MaxLines }
                .let { limits ->
                    if (lines.layer == null) limits.singleOrNull()
                    else limits.firstOrNull { it.layer == lines.layer }
                }
        if (parameter != null) arguments[parameter.name] = PenpotLines.code(lines.count)
        else
            problem(
                PenpotScreenRule.Blueprint,
                "$where has `$written`, but `$component` ${if (lines.layer == null) "has no text, or several ones: name it" else "draws no text `${lines.layer}`: write the name of one of its texts"}, as `${PenpotFact.Lines(lines.count, "title").said}`, or take it out of the copy",
            )
    }
    // Its field selects its text on focus
    if (own.selectsAll && !main.selectsAll) {
        val written: String = "field.selectAll"
        if (takes(SelectOnFocusParameter, written)) arguments[SelectOnFocusParameter] = "true"
    }
    // The focus skips the content of its slots
    val notFocusableSlots: MutableSet<String> = mutableSetOf()
    own.focusSkips
        .filter { it !in main.focusSkips }
        .forEach { layer ->
            val isSlot: Boolean =
                api.parameters.any {
                    it.content is PenpotParameterContent.Slot && it.layer == layer
                }
            if (isSlot) notFocusableSlots += layer
            else
                problem(
                    PenpotScreenRule.Blueprint,
                    "$where has `${PenpotFact.FocusSkips(layer).said}`, but `$component` has no copy `$layer` that the screen draws: say it in the component, or take it out of the copy",
                )
        }
    // What its keys do: the ones of its main are in its component
    if (own.keys.isNotEmpty()) {
        val written: String = PenpotFact.Key(own.keys.first()).said
        val enterKey: PenpotKeyBinding? = own.keys.firstOrNull { it.key == PenpotKey.Enter }
        when {
            field == null || field == PenpotTextField.Code ->
                problem(
                    PenpotScreenRule.Blueprint,
                    "$where has `$written`, but `$component` isn't a text field: the keys act while a field has the focus, so take it out of the copy",
                )
            enterKey != null && enter != null ->
                problem(
                    PenpotScreenRule.Blueprint,
                    "$where has `${PenpotFact.Key(enterKey).said}` and `${PenpotFact.Enter(enter).said}`: keep one",
                )
        }
    }
    // A key of its main submits the board
    if (api.parameters.any { it.name == PenpotKeyboard.SubmitParameter } && literal == 0) {
        arguments[PenpotKeyboard.SubmitParameter] = "{ $SubmitClick }"
        submitFields += where
    }
    // The copy that has the focus when the board opens
    if (own.startsFocus || main.startsFocus) {
        if (literal > 0) {
            problem(
                PenpotScreenRule.Blueprint,
                "$where has `${PenpotFact.StartsFocus.said}` in an item of a list, which has many copies: say it in a copy out of the list",
            )
        } else {
            startFocus += where
            imports += "androidx.compose.ui.focus.focusRequester"
            modifiers += "focusRequester($StartFocus)"
        }
    }
    // The copy scrolls in its place, of a component that doesn't scroll itself
    val scrolls: Boolean = own.scrolls && !main.scrolls
    if (scrolls) {
        val written: String = PenpotFact.Scrolls.said
        val outer: String? = scrollingRow
        when {
            node.string("layoutItemHSizing") == "auto" ->
                problem(
                    PenpotScreenRule.Blueprint,
                    "$where has `$written`, but its width hugs its component, so it always fits: make it fill its parent or give it a sizing token",
                )
            outer != null ->
                problem(
                    PenpotScreenRule.Blueprint,
                    "$where has `$written` inside $outer, which scrolls horizontally too and gives it no width: scroll only one of them",
                )
            else -> modifiers += horizontalScroll()
        }
    }
    // Its text is hidden where its row has no room for it
    val collapsed: String? = own.collapses ?: main.collapses
    if (collapsed != null) {
        val written: String = PenpotFact.Collapses(collapsed).said
        when {
            path.size > 1 || node in collapseLayers ->
                modifiers += "${PenpotCollapse.copy(collapsePrefix)}()"
            own.collapses != null ->
                problem(
                    PenpotScreenRule.Blueprint,
                    "$where has `$written`, but it isn't in a row with other layers, so its text always has room: put it in a row, or remove it",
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
        val said: List<ScreenSubmitButton> = submitButtons.filter { it.isSaid }
        val button: ScreenSubmitButton? =
            when {
                said.size == 1 -> said.single()
                said.isEmpty() && submitButtons.size == 1 -> submitButtons.single()
                else -> null
            }
        val submit: String = PenpotFact.Enter(PenpotEnter.Submit).said
        val fields: String = submitFields.distinct().joinToString(" and ")
        when {
            button != null -> keyed = keyed.replace(SubmitClick, button.click)
            submitButtons.isEmpty() ->
                boardProblem(
                    PenpotScreenRule.Blueprint,
                    "$fields ${if (submitFields.size > 1) "have" else "has"} `$submit`, but the board has no copy of a `${PenpotFact.Click(PenpotClickable.Button).said}` that Enter clicks: add one, or write `${PenpotFact.Enter(PenpotEnter.Next).said}`",
                )
            else -> {
                val buttons: List<ScreenSubmitButton> = said.ifEmpty { submitButtons }
                boardProblem(
                    PenpotScreenRule.Blueprint,
                    "$fields ${if (submitFields.size > 1) "have" else "has"} `$submit`, and the board has the buttons ${buttons.joinToString(" and ") { it.where }}: say `$submit` in the one that Enter clicks only",
                )
            }
        }
    }
    // Without its button, Enter does nothing
    keyed = keyed.replace(SubmitClick, "Unit")
    if (startFocus.size > 1) {
        boardProblem(
            PenpotScreenRule.Blueprint,
            "${startFocus.joinToString(" and ")} have `${PenpotFact.StartsFocus.said}`, and the focus starts in one: keep it in one",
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
