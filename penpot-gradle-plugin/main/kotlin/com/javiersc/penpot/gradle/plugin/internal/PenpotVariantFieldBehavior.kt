package com.javiersc.penpot.gradle.plugin.internal

/**
 * What its keys do while the field has the focus, as `onKey(Key.DirectionUp, action = { … })`: they
 * step its number between `minValue` and `maxValue`, move the focus, or call `onSubmit` or
 * `onDismiss`.
 */
internal fun PenpotVariantWriter.keyCalls(
    shape: PenpotShape,
    value: String,
    onValueChange: String,
): List<Call>? {
    if (writing.facts.keys.isEmpty()) return emptyList()
    val actions: Set<PenpotKeyAction> = writing.facts.keys.map { it.action }.toSet()
    val steps: Boolean =
        PenpotKeyAction.Increment in actions || PenpotKeyAction.Decrement in actions
    fun bound(name: String, default: String, doc: String): String? =
        if (!steps) name
        else
            behavior(
                shape,
                name = name,
                type = "Int",
                default = default,
                content = PenpotParameterContent.Other,
                doc = doc,
            )
    fun callback(name: String, action: PenpotKeyAction, doc: String): String? =
        if (action !in actions) name
        else
            param(
                shape,
                type = "() -> Unit",
                kind = ParamKind.Click,
                content = PenpotParameterContent.Callback,
                doc = doc,
                name = name,
                checkLayerName = false,
            )
    val field =
        PenpotKeyboard.Field(
            value = value,
            onValueChange = onValueChange,
            minValue =
                bound(
                    PenpotKeyboard.MinValueParameter,
                    PenpotKeyboard.MinValue,
                    "the smallest number that its keys step down to.",
                ) ?: return null,
            maxValue =
                bound(
                    PenpotKeyboard.MaxValueParameter,
                    PenpotKeyboard.MaxValue,
                    "the largest number that its keys step up to.",
                ) ?: return null,
            submit =
                "${callback(PenpotKeyboard.SubmitParameter, PenpotKeyAction.Submit, "called when a key of the field `${shape.name}` submits it.") ?: return null}()",
            dismiss =
                "${callback(PenpotKeyboard.DismissParameter, PenpotKeyAction.Dismiss, "called when a key of the field `${shape.name}` dismisses it.") ?: return null}()",
        )
    if (PenpotKeyAction.Next in actions || PenpotKeyAction.Previous in actions) {
        usesFocusManager = true
    }
    writing.helpers += PenpotKeyboard.OnKey
    writing.imports += PenpotKeyboard.OnKeyImports
    return writing.facts.keys.map { binding ->
        val action: PenpotKeyboard.Code = PenpotKeyboard.action(binding.action, field)
        writing.imports += action.imports
        Call(
            "onKey",
            listOfNotNull(
                Arg(null, binding.key.code),
                Arg("shift", "true").takeIf { binding.key.shift },
                Arg("action", "{ ${action.code} }", isLambda = true),
            ),
        )
    }
}

/**
 * The parameters that every text field takes from Compose's one, and passes to it: if it is enabled
 * and can be edited, and what its keyboard is and does. What it is decides the default keyboard:
 * one with a search key, or one for passwords.
 */
internal fun PenpotVariantWriter.textFieldBehavior(shape: PenpotShape): List<Arg>? {
    val keyboard: String = keyboard()
    val options: List<ComposeOption> =
        listOf(
            ComposeOption(
                name = "enabled",
                type = "Boolean",
                default = "true",
                content = PenpotParameterContent.Other,
                doc = "if it can be focused and edited.",
            ),
            ComposeOption(
                name = "readOnly",
                type = "Boolean",
                default = "$isChoice",
                content = PenpotParameterContent.Other,
                doc = "if its text can be selected but not edited.",
            ),
            ComposeOption(
                name = "keyboardOptions",
                type = "KeyboardOptions",
                default = keyboard,
                content = PenpotParameterContent.Other,
                doc =
                    "the keyboard, as the one for numbers, which takes only them, and its action key.",
            ),
            ComposeOption(
                name = "keyboardActions",
                type = "KeyboardActions",
                default = "KeyboardActions.Default",
                content = PenpotParameterContent.Other,
                doc = "what the action key of the keyboard does.",
            ),
        )
    return options.map { option ->
        val name: String =
            behavior(shape, option.name, option.type, option.default, option.content, option.doc)
                ?: return null
        Arg(name, name)
    }
}

/**
 * The keyboard of the field: one with a search key, one for passwords or for what is written in it,
 * as an email, and the action key of what its Enter does.
 */
internal fun PenpotVariantWriter.keyboard(
    field: PenpotTextField? = writing.facts.textField
): String {
    val options: PenpotKeyboard.Code = PenpotKeyboard.options(field, writing.facts.enter)
    writing.imports += options.imports
    return options.code
}

/** How the text of a password is drawn: as dots, unless its visibility layer shows it. */
internal fun PenpotVariantWriter.passwordTransformation(): String {
    writing.imports += PenpotComponentImports.PasswordVisualTransformation
    val hidden = "PasswordVisualTransformation()"
    if (visibilityLayer == null) return hidden
    writing.imports += PenpotComponentImports.VisualTransformation
    return "if ($IsTextVisible) VisualTransformation.None else $hidden"
}

/** The layer `toggle visibility` of a password, which shows and hides its text. */
internal fun PenpotVariantWriter.visibilityToggle(shape: PenpotShape, call: Call): Call? {
    val isVisible: String =
        param(
            shape,
            type = "Boolean",
            kind = ParamKind.Value,
            content = PenpotParameterContent.PasswordShown,
            doc = "if the text of the password is shown.",
            name = IsTextVisible,
            checkLayerName = false,
        ) ?: return null
    val onChange: String =
        param(
            shape,
            type = "(Boolean) -> Unit",
            kind = ParamKind.Click,
            content = PenpotParameterContent.Callback,
            doc = "called when a click on `${shape.name}` shows or hides the text.",
            name = "onTextVisibleChange",
            checkLayerName = false,
        ) ?: return null
    writing.imports += listOf(PenpotComponentImports.Toggleable, PenpotComponentImports.Role)
    writing.hasClick = true
    val toggle: Call =
        clickCall(
            shape = shape,
            shapeExpression = null,
            isRow = false,
            rises = false,
            enabled = "true",
            source = null,
            click =
                Call(
                    "toggleable",
                    listOf(
                        Arg("value", isVisible),
                        Arg("role", "Role.Checkbox"),
                        Arg("interactionSource", "null"),
                        Arg("indication", ClickEffectsName),
                        Arg("onValueChange", onChange),
                    ),
                ),
        )
    val clicks: List<Call> = listOfNotNull(clickSpaces[shape], accessibleName(shape), toggle)
    return call.copy(modifiers = clicks + call.modifiers)
}

/** The layers that a component that is a field edits. */
internal fun PenpotVariantWriter.checkTextField() {
    val textField: PenpotTextField = writing.facts.textField ?: return
    val isSlot: Boolean =
        visibilityLayer?.component != null &&
            visibilityLayer.componentKind == PenpotComponentKind.Component
    if (isSlot) {
        textFieldProblem(
            "`$VisibilityLayer` is a copy of `${visibilityLayer.component}`, whose " +
                "click is its own: make it a copy of an icon, or a board with one"
        )
    }
    if (textField == PenpotTextField.Code) {
        codeCells = codeCells()
    } else if (valueLayer == null && placeholderLayer == null && passwordCopy == null) {
        val copy: String =
            if (!isPassword) "" else ", or put in it one copy of a component with `field`"
        textFieldProblem(
            "it has no text `$FieldValue`: name the text that is edited " +
                "`$FieldValue`, and the one shown while it is empty " +
                "`$FieldPlaceholder`$copy"
        )
    }
}

internal fun PenpotVariantWriter.textFieldProblem(message: String) {
    val written: String = writing.facts.textField?.let(PenpotFact::Field)?.said ?: "field"
    problem(PenpotComponentRule.Blueprint, "it is a `$written`, and $message")
}

/** The cells of a code: the copies of one component that are all the layers of a board. */
internal fun PenpotVariantWriter.codeCells(): CodeCells? {
    val boards: List<PenpotShape> =
        (listOf(variant.root) + layers(variant.root)).filter { it.hasCells }
    val board: PenpotShape? = boards.singleOrNull()
    if (board == null || !board.hasFlow) {
        textFieldProblem(
            "it has ${boards.size} boards of cells: put its cells in one board with a " +
                "flex layout, a copy of the same component for each character"
        )
        return null
    }
    val name: String = board.children.first().component.orEmpty()
    val cell: PenpotComponent? = generator.componentsByName[name]
    val functionName: String? = writing.functionNames[name]
    if (cell == null || functionName == null) {
        textFieldProblem("the component of its cells, `$name`, is not generated: include it")
        return null
    }
    val property: String? = cell.variants.flatMap { it.properties.keys }.distinct().singleOrNull()
    val values: List<String> = cell.variants.mapNotNull { it.properties[property] }.distinct()
    val states: List<String> =
        listOf("active", "empty", "filled").mapNotNull { state ->
            values.firstOrNull { it.trim().lowercase() == state }?.toPascalName()
        }
    val selected: String? =
        values.firstOrNull { it.trim().lowercase() == "selected" }?.toPascalName()
    val stateCount: Int = if (selected == null) 3 else 4
    if (property == null || states.size != 3 || values.size != stateCount) {
        textFieldProblem(
            "its cells are copies of `$name`, with the variants " +
                "${cell.variants.joinToString { it.label() }}: give it one property " +
                "with the values `active`, `empty` and `filled`, the states of a cell, and " +
                "`selected` for a filled one that is chosen to be replaced"
        )
        return null
    }
    val texts: List<String> =
        cell.variants
            .flatMap { variant -> layers(variant.root).filter { it.type == "text" } }
            .map { it.name.toCamelName() }
            .distinct()
    if (texts.size != 1) {
        textFieldProblem(
            "`$name`, its cell, has ${texts.size} texts: leave one, the character of " +
                "the cell, with the same name in every variant"
        )
        return null
    }
    variant.cellTexts
        .filterValues { it.size > 1 }
        .forEach { (state, different) ->
            textFieldProblem(
                "its cells in the state `$state` have different texts, " +
                    "${different.joinToString { "`$it`" }}: give them the same one"
            )
            return null
        }
    fun cellText(state: String): String = variant.cellTexts[state]?.singleOrNull().orEmpty()
    return CodeCells(
        board = board,
        component = name,
        enum = "$functionName${property.toPascalName()}",
        property = property.toCamelName(),
        active = states[0],
        empty = states[1],
        filled = states[2],
        selected = selected,
        character = texts.single(),
        activeText = cellText("active"),
        emptyText = cellText("empty"),
    )
}

/**
 * A code: one text field, with the [modifiers] of the board of its [cells], which draws them in the
 * [layout] of the board, one for each character. The cell is a slot that takes its state and its
 * character.
 */
internal fun PenpotVariantWriter.codeField(
    cells: CodeCells,
    layout: Call,
    modifiers: List<Call>,
    parent: Parent,
): Call? {
    val board: PenpotShape = cells.board
    val copies: List<PenpotShape> = board.children
    val placements: List<List<Call>> = copies.map { placement(it, parent, board) }
    if (placements.distinct().size > 1) {
        problem(
            PenpotComponentRule.Sizes,
            "the cells of ${board.what()} have different sizes or alignments: give " +
                "all of them the same ones",
        )
        return null
    }
    val overrides: List<String> =
        copies.flatMap(generator::touched).distinct().filter { it in StyleOverrides }
    if (overrides.isNotEmpty()) {
        problem(
            PenpotComponentRule.Overrides,
            "the cells of ${board.what()} override " +
                "${overrides.joinToString { "`$it`" }} of `${cells.component}`: change " +
                "it in its variants instead",
        )
        return null
    }
    writing.uses += cells.component
    val value: String =
        param(
            board,
            type = "String",
            kind = ParamKind.Value,
            content = PenpotParameterContent.Code,
            doc = "the characters of the code that are written.",
            name = FieldValue,
            checkLayerName = false,
        ) ?: return null
    val onValueChange: String =
        param(
            board,
            type = "(String) -> Unit",
            kind = ParamKind.Click,
            content = PenpotParameterContent.Callback,
            doc = "called with the new code, of up to ${copies.size} characters.",
            name = "onValueChange",
            checkLayerName = false,
        ) ?: return null
    val cell: String =
        param(
            board,
            type =
                "@Composable (${cells.property}: ${cells.enum}, " +
                    "${cells.character}: String) -> Unit",
            kind = ParamKind.Slot,
            content =
                PenpotParameterContent.Cell(
                    cells.component,
                    listOf(cells.property, cells.character),
                ),
            doc =
                "a cell, a copy of `${cells.component}`, with its state and its " +
                    "${codeCellsDoc(cells)}.",
            name = "cell",
            checkLayerName = false,
        ) ?: return null
    val behavior: List<Arg> = textFieldBehavior(board) ?: return null
    val interactionSource: String = interactionSource(board) ?: return null
    writing.imports += CodeFieldImports
    val selected: String? = cells.selected
    if (selected != null) writing.imports += CodeSelectionImports
    writing.helpers +=
        codeField(cells.hasCursor, if (selected == null) WrittenCodeCells else ChosenCodeCells)
    // A chosen filled cell leaves the next empty one as such
    val isChosen: String = if (selected == null) "" else " && position == index"
    val isActive = "isFocused && index == $value.length$isChosen"
    val selectedState: String =
        if (selected == null) ""
        else "isFocused$isChosen && index < $value.length -> ${cells.enum}.$selected; "
    val state: String =
        "when { $selectedState" +
            "index < $value.length -> ${cells.enum}.${cells.filled}; " +
            "$isActive -> ${cells.enum}.${cells.active}; " +
            "else -> ${cells.enum}.${cells.empty} }"
    val hasTexts: Boolean = cells.activeText.isNotEmpty() || cells.emptyText.isNotEmpty()
    val activeText: String = cells.activeText.literal()
    val character: String =
        if (!hasTexts) "$value.getOrNull(index)?.toString().orEmpty()"
        else
            "when { index < $value.length -> $value[index].toString(); $isActive -> " +
                (if (cells.hasCursor) "if (isCursorShown) $activeText else \"\"" else activeText) +
                "; else -> ${cells.emptyText.literal()} }"
    val cellModifiers: MutableList<Call> = placements.first().toMutableList()
    if (cells.hasCursor) {
        writing.imports += CodeCursorImports
        val hasWidth: Boolean = cellModifiers.any {
            it.function in WidthFunctions ||
                (it.function == "weight" &&
                    (layout.function == "Row" || layout.function == equalSharesRow()))
        }
        if (!hasWidth) {
            writing.imports += KeepSizeImports
            writing.helpers += KeepSize
            cellModifiers += Call("keepSize", listOf(Arg(null, "$isActive && !isCursorShown")))
        }
    }
    if (hasTexts) {
        writing.imports += "androidx.compose.ui.semantics.clearAndSetSemantics"
        cellModifiers +=
            Call(
                function = "then",
                arguments =
                    listOf(
                        Arg(
                            null,
                            "if (index < $value.length) Modifier " +
                                "else Modifier.clearAndSetSemantics {}",
                        )
                    ),
            )
    }
    if (selected != null) {
        cellModifiers += Call("choosesCell", listOf(Arg(null, "index"), Arg(null, "choose")))
    }
    val content =
        Call(
            function = cell,
            arguments =
                listOf(
                    Arg(null, state),
                    Arg(null, character),
                ),
        )
    val item: Call = slotBox(content, cellModifiers)
    val repeat =
        Call(
            function = "repeat",
            arguments = listOf(Arg(null, "${copies.size}")),
            lambda = listOf("index"),
            children = listOf(item),
        )
    return Call(
        function = "CodeField",
        arguments =
            listOf(
                Arg("value", value),
                Arg("onValueChange", onValueChange),
                Arg("length", "${copies.size}"),
            ) + behavior + Arg("interactionSource", interactionSource),
        modifiers = modifiers,
        lambda =
            listOfNotNull(
                "isFocused",
                "isCursorShown".takeIf { cells.hasCursor },
                "position".takeIf { selected != null },
                "choose".takeIf { selected != null },
            ),
        children = listOf(layout.copy(children = listOf(repeat.withoutShare(layout.function)))),
    )
}

/** What the [cells] show, for the documentation. */
internal fun PenpotVariantWriter.codeCellsDoc(cells: CodeCells): String {
    fun text(value: String): String = if (value.isEmpty()) "nothing" else "`$value`"
    return when {
        cells.hasCursor ->
            "text: its character in a filled cell, the cursor of the design, " +
                "`${cells.activeText}`, which blinks, in the active one and " +
                "${text(cells.emptyText)} in the empty ones"
        cells.activeText != cells.emptyText ->
            "text: its character in a filled cell, ${text(cells.activeText)} in the " +
                "active one and ${text(cells.emptyText)} in the empty ones"
        cells.emptyText.isEmpty() -> "character, empty in the cells that aren't filled"
        else -> "character, or `${cells.emptyText}` in the cells that aren't filled"
    }
}
