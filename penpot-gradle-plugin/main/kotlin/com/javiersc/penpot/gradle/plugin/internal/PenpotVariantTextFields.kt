package com.javiersc.penpot.gradle.plugin.internal

/**
 * A text field, the `value` or the `placeholder` text of a component that is a field: a
 * `BasicTextField` with the style of the text, which shows the placeholder in its own style while
 * the value is empty. It has one line, unless it is `multiline`, and takes the parameters of
 * Compose's one.
 */
internal fun PenpotVariantWriter.textField(
    shape: PenpotShape,
    parent: Parent,
    parentShape: PenpotShape?,
): Call? {
    val box: FieldBox? = fieldBox(shape, parent, parentShape)
    val modifiers: List<Call> = placement(shape, parent, parentShape) + box?.size.orEmpty()
    val textStyle: TextStyleCall? = textStyle(shape)?.let { it.aligned(box?.textAlign) }
    val placeholderStyle: TextStyleCall? = placeholderLayer?.let {
        if (it === shape) textStyle else textStyle(it)?.aligned(box?.textAlign)
    }
    val value: String =
        param(
            shape,
            type = "String",
            kind = ParamKind.Value,
            content = PenpotParameterContent.FieldText(shape.name),
            doc = "the text of the field `${shape.name}`.",
            name = FieldValue,
            checkLayerName = false,
        ) ?: return null
    val onValueChange: String =
        param(
            shape,
            type = "(String) -> Unit",
            kind = ParamKind.Click,
            content = PenpotParameterContent.Callback,
            doc = "called with the new text when the field `${shape.name}` is edited.",
            name = "on value change",
            checkLayerName = false,
        ) ?: return null
    val placeholder: String? = placeholderLayer?.let { layer ->
        // The field is drawn before it
        if (layer !== shape) checkOptional(layer)
        param(
            layer,
            type = "String",
            kind = ParamKind.Value,
            content = PenpotParameterContent.Placeholder(layer.name),
            doc = "the text of `${layer.name}`, shown while the field is empty.",
            name = FieldPlaceholder,
        ) ?: return null
    }
    val behavior: List<Arg> = textFieldBehavior(shape) ?: return null
    // A copy that is `multiline` wraps its text, and another one keeps it on one line
    val singleLine: Arg =
        when (writing.facts.textField) {
            PenpotTextField.Password -> Arg("singleLine", "true")
            else -> {
                val name: String =
                    behavior(
                        shape,
                        name = "singleLine",
                        type = "Boolean",
                        default = "${writing.facts.textField != PenpotTextField.Multiline}",
                        content = PenpotParameterContent.Other,
                        doc =
                            "if its text is on one line; false wraps it in as many " +
                                "lines as it needs.",
                    ) ?: return null
                Arg("singleLine", name)
            }
        }
    val transformation: String =
        if (isPassword) passwordTransformation()
        else
            behavior(
                shape,
                name = "visualTransformation",
                type = "VisualTransformation",
                default = "VisualTransformation.None",
                content = PenpotParameterContent.Other,
                doc = "how the text is shown, as a date with its separators.",
            ) ?: return null
    val shown: Arg = styledParts(shape, transformation) ?: return null
    val source: String = interactionSource(shape) ?: return null
    // The field and its box know that it has the focus from the same interactions
    val interactionSource: String =
        if (!usesFocus) source
        else
            PenpotFieldStates.Source.also {
                clickSources[it] = "$source ?: "
            }
    // A copy can select its text on focus, although its component doesn't
    val selectOnFocus: String =
        behavior(
            shape,
            name = "selectOnFocus",
            type = "Boolean",
            default = "${writing.facts.selectsAll && !isChoice}",
            content = PenpotParameterContent.Other,
            doc =
                "if it selects all of its text when it gets the focus, so typing " + "replaces it.",
        ) ?: return null
    val keys: List<Call> = keyCalls(shape, value, onValueChange) ?: return null
    if (textStyle == null) return null
    writing.imports += listOf(PenpotComponentImports.SolidColor)
    writing.imports += SelectableTextFieldImports
    writing.helpers += SelectableTextField
    writing.imports += TakenInputImports
    writing.helpers += TakenInput
    val arguments: MutableList<Arg> =
        (listOf(
                Arg("value", value),
                Arg("onValueChange", onValueChange),
                Arg("selectOnFocus", selectOnFocus),
                Arg("textStyle", call = textStyle.call),
            ) +
                behavior +
                singleLine +
                shown +
                Arg("interactionSource", interactionSource) +
                Arg("cursorBrush", "SolidColor(${textStyle.color})"))
            .toMutableList()
    if (placeholder != null && placeholderStyle != null) {
        // One that wraps in the design has all its lines in a field of one line too
        val lines: Int? = placeholderLayer?.let {
            designLines(it, parent, parentShape, checks = false)
        }
        val isOneLine: Arg = if (lines == 1) singleLine else Arg("singleLine", "false")
        writing.imports += PlaceholderDecorationImports
        writing.helpers += placeholderDecoration(generator.themePrefix)
        writing.sharedFiles += PenpotSharedFile.BaseText
        arguments +=
            Arg(
                "decorationBox",
                call =
                    Call(
                        "placeholderDecoration",
                        listOf(
                            Arg("value", value),
                            Arg("placeholder", placeholder),
                            Arg("style", call = placeholderStyle.call),
                            isOneLine,
                            Arg(
                                "contentAlignment",
                                // The field is narrower than its place
                                box?.alignment
                                    ?: when (generator.alignment(shape)) {
                                        "TextAlign.Center" -> "Alignment.TopCenter"
                                        "TextAlign.End" -> "Alignment.TopEnd"
                                        else -> "Alignment.TopStart"
                                    },
                            ),
                        ),
                    ),
            )
    } else if (box != null) {
        writing.imports += AlignedDecorationImports
        writing.helpers += AlignedDecoration
        val space: PenpotClickEffects.Token = PenpotClickEffects.Token.SpaceY
        val sides: String =
            generator.clickToken(space)
                ?: space.value.also { writing.imports += PenpotComponentImports.Dp }
        arguments +=
            Arg(
                "decorationBox",
                call =
                    Call(
                        "alignedDecoration",
                        listOf(Arg(null, box.alignment), Arg(null, sides)),
                    ),
            )
    }
    val opens: Call? = if (!isChoice) null else choiceArea(isText = true) ?: return null
    return Call(
        function = "SelectableTextField",
        arguments = arguments,
        modifiers =
            modifiers +
                listOfNotNull(
                    Call("focusRequester", listOf(Arg(null, FieldFocus)))
                        .takeIf { usesFieldFocus }
                        ?.also {
                            writing.imports += "androidx.compose.ui.focus.focusRequester"
                        },
                    opens,
                    if (errorState == null) null
                    else {
                        writing.imports += PenpotFieldStates.ErrorImports
                        writing.helpers += PenpotFieldStates.ErrorSemantics
                        Call(
                            PenpotFieldStates.FieldError,
                            listOf(Arg(null, PenpotFieldStates.Error)),
                        )
                    },
                ) +
                keys +
                baseline(
                    shape,
                    isCentered =
                        box?.alignment in
                            setOf(
                                "Alignment.Center",
                                "Alignment.CenterStart",
                                "Alignment.CenterEnd",
                            ),
                ) +
                listOfNotNull(
                    Call(PenpotTextWidth.CenterFunction)
                        .takeIf {
                            box?.alignment == "Alignment.Center" && shape.growType == "auto-width"
                        }
                        ?.also {
                            writing.imports += PenpotTextWidth.Imports
                            writing.helpers += PenpotTextWidth.Center
                        }
                ),
    )
}

/**
 * The [transformation] of the text of a field, with the words that its [value] has in another style
 * in the design, whose texts are a parameter named after them; null with a problem.
 */
internal fun PenpotVariantWriter.styledParts(value: PenpotShape, transformation: String): Arg? {
    val name = "visualTransformation"
    if (value.parts.isEmpty()) return Arg(name, transformation)
    val parts: List<Arg> =
        value.parts
            .groupBy { it.name.trim() }
            .map { (name, words) ->
                // A word in a line has no alignment of its own
                fun PenpotShape.style(): Pair<Map<String, String>, Any> =
                    tokens to textStyles.map { it - "textAlign" }
                val isMixed: Boolean = words.distinctBy { it.style() }.size > 1
                if (name in value.plainParts || isMixed) {
                    problem(
                        PenpotComponentRule.Names,
                        "the words named `$name` of `${value.name}` have several " +
                            "styles: give the ones with another color or " +
                            "typography a name of their own, as `highlight`",
                    )
                    return null
                }
                val word: PenpotShape =
                    words.firstOrNull { generator.alignment(it) == null } ?: words.first()
                val style: TextStyleCall = textStyle(word) ?: return null
                val texts: String =
                    behavior(
                        value,
                        name = name,
                        type = "List<String>",
                        default = "emptyList()",
                        content =
                            PenpotParameterContent.StyledTexts(PenpotStyledValues.Value, name),
                        doc = PenpotStyledValues.doc(name),
                    ) ?: return null
                Arg(
                    null,
                    call =
                        Call(
                            "StyledWords",
                            listOf(
                                Arg("words", texts),
                                Arg("style", call = style.call),
                            ),
                        ),
                )
            }
    writing.imports += StyledValueImports
    writing.helpers += StyledValue
    return Arg(
        name,
        call =
            Call(
                "StyledValue",
                listOf(
                    Arg("transformation", transformation),
                    Arg("parts", call = Call("listOf", parts)),
                ),
            ),
    )
}

/**
 * [board] is the box of the field, the nearest board around its text with a background, a border or
 * corners in some variant: a click on its padding, or on an icon in it that isn't clicked, is a
 * click on the field.
 */
internal fun PenpotVariantWriter.isFieldArea(board: PenpotShape): Boolean {
    val field: PenpotShape = valueLayer ?: placeholderLayer ?: return false
    fun boxes(shape: PenpotShape): List<PenpotShape>? =
        if (field in shape.children) listOf(shape)
        else shape.children.firstNotNullOfOrNull(::boxes)?.let { it + shape }
    val box: PenpotShape? =
        boxes(variant.root)?.firstOrNull { layer ->
            counterparts(layer).any(generator::isPainted)
        }
    return box === board
}

/**
 * The size and the alignment of a field that is alone in the row of its box and hugs its text, as
 * the number of a stepper, or null for another one. A field as wide as its text changes its width
 * as it is edited, and only a click on the text reaches it, so it takes the whole box, with the
 * text where the row has it.
 */
internal fun PenpotVariantWriter.fieldBox(
    shape: PenpotShape,
    parent: Parent,
    parentShape: PenpotShape?,
): FieldBox? {
    if (parent != Parent.Row || parentShape == null) return null
    if (!holdsField(parentShape)) return null
    val (alignment: String, textAlign: String?) =
        when (parentShape.justifyContent) {
            "start" -> "Alignment.CenterStart" to null
            "center" -> "Alignment.Center" to "TextAlign.Center"
            "end" -> "Alignment.CenterEnd" to "TextAlign.End"
            else -> return null
        }
    val height: String? =
        if (parentShape.padding.values.any { it > 0.0 }) null
        else
            described {
                (extent(parentShape, horizontal = false, Parent.Box) as? Extent.Minimum)?.reference
            }
    val minHeight: Call? = height?.let {
        writing.imports += PenpotComponentImports.HeightIn
        Call("heightIn", listOf(Arg("min", it)))
    }
    return FieldBox(
        size = listOfNotNull(Call("weight", listOf(Arg(null, "1f"))), minHeight),
        alignment = alignment,
        textAlign = textAlign,
    )
}

/** [board] is the box of a field, a row with only its text, as wide as it is. */
internal fun PenpotVariantWriter.holdsField(board: PenpotShape): Boolean {
    val field: PenpotShape =
        board.children.filterNot { it.isAbsolute }.singleOrNull() ?: return false
    return (field === valueLayer || field === placeholderLayer) &&
        field.horizontalSizing != "fill" &&
        board.hasFlow &&
        board.flexDirection == "row" &&
        board.horizontalSizing != "auto"
}
