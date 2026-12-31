package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/** `notFocusable()` for a clicked layer or a copy that the focus of the keyboard skips. */
internal fun PenpotVariantWriter.notFocusable(shape: PenpotShape): Call? {
    if (shape.name.trim() !in writing.facts.focusSkips) return null
    writing.helpers += NotFocusable
    writing.imports += NotFocusableImports
    return Call("notFocusable")
}

/** The name of what is written by hand in the place of the [copy], or of its component. */
internal fun PenpotVariantWriter.customOf(copy: PenpotShape): String? =
    copy.facts.custom ?: generator.componentsByName[copy.component]?.facts?.custom

/**
 * If a [copy] can be what it says: the screen that draws the copy in its slot does it, but turning,
 * which the slot does. A copy of an icon only turns, and says what it is if it is the one that
 * shows a password, and the one of an image glows too, or it is written by hand and nothing else:
 * its picture is data of the app.
 */
internal fun PenpotVariantWriter.checkCopyFacts(copy: PenpotShape): Boolean {
    val said: List<PenpotFact> = copy.facts.withoutDestinations().all
    if (said.isEmpty()) return true
    val custom: PenpotFact? = customOf(copy)?.let(PenpotFact::Custom)
    val (kind: String, taken: List<String>, others: List<PenpotFact>) =
        when (copy.componentKind) {
            PenpotComponentKind.Icon ->
                Triple(
                    "an icon",
                    listOf(PenpotFact.Spins.said),
                    said.filter {
                        it !is PenpotFact.Spins &&
                            !(it is PenpotFact.AccessibleName && copy === visibilityLayer)
                    },
                )
            PenpotComponentKind.Image ->
                if (custom != null)
                    Triple("an image written by hand", listOf(custom.said), said - custom)
                else
                    Triple(
                        "an image",
                        listOf(PenpotFact.Spins.said, "effects.glow"),
                        said.filter { it !is PenpotFact.Spins && it !is PenpotFact.Glow },
                    )
            PenpotComponentKind.Component -> Triple("a component", emptyList(), emptyList())
        }
    if (others.isNotEmpty()) {
        problem(
            PenpotComponentRule.Blueprint,
            "${copy.what()} has ${said.joinToString(" and ") { "`${it.said}`" }}, " +
                "but it is a copy of $kind, which only takes " +
                "${taken.joinToString(" and ") { "`$it`" }}: remove the others",
        )
        return false
    }
    if (copy.componentKind == PenpotComponentKind.Component && copy.facts.glow != null) {
        problem(
            PenpotComponentRule.Blueprint,
            "${copy.what()} has `effects.glow`, " +
                "but its component, `${copy.component}`, draws its picture: say it " +
                "there, in the picture, or remove it",
        )
        return false
    }
    val errors: List<String> = copy.facts.copyErrors()
    errors.forEach { problem(PenpotComponentRule.Blueprint, "${copy.what()}: $it") }
    return errors.isEmpty()
}

/**
 * The [copy] of a component that is written by hand: a slot in the place of the copy, which takes
 * nothing, as only the code knows what that component has.
 */
internal fun PenpotVariantWriter.customSlot(
    copy: PenpotShape,
    custom: String,
    modifiers: List<Call>,
): Call? {
    val slot: String =
        param(
            copy,
            type = "@Composable () -> Unit",
            kind = ParamKind.Slot,
            content = PenpotParameterContent.Slot(copy.name, takes = emptyList()),
            doc =
                "the content of `${copy.name}`, a copy of `${copy.component}`, which is " +
                    "written by hand, as `${PenpotFact.Custom(custom).said}`.",
        ) ?: return null
    return slotBox(Call(slot), modifiers)
}

/**
 * The null callback that a copy of a clickable component takes, if its component says that it isn't
 * clicked.
 */
internal fun PenpotVariantWriter.notClicked(copy: PenpotShape): SlotArgument? {
    if (copy.name.trim() !in writing.facts.notClicked) return null
    val clickable: PenpotClickable =
        generator.componentsByName[copy.component]?.facts?.clickable ?: return null
    val (name: String, type: String) = callback(clickable)
    return SlotArgument(name, type, "null")
}

/**
 * The [modifier] that keeps what is over the copy of the field of a password over its box, or null
 * if its message never is under it.
 */
internal fun PenpotVariantWriter.fieldMessage(modifier: String): Call? {
    if (passwordCopy?.component !in generator.overlaidFields) return null
    usesFieldMessage = true
    return Call(modifier, listOf(Arg(null, PenpotFieldMessage.Height)))
}

/** What hides the text of the copy of a text field that a password has. */
internal fun PenpotVariantWriter.password(copy: PenpotShape): List<SlotArgument> {
    if (copy !== passwordCopy) return emptyList()
    return listOf(
        SlotArgument(
            name = "visualTransformation",
            type = "VisualTransformation",
            value = passwordTransformation(),
        ),
        SlotArgument(
            "keyboardOptions",
            "KeyboardOptions",
            keyboard(PenpotTextField.Password),
        ),
    )
}

/**
 * The value of the style [param] that the copy [shape] overrides, as `BorderStroke(…)`, for the
 * composable of its component; null with a problem.
 */
internal fun PenpotVariantWriter.overrideValue(
    shape: PenpotShape,
    param: StyleParam,
    targetStyle: RootStyle,
    override: PenpotShape? = shape.overrides,
): String? {
    if (override == null) return null
    val tokens: Map<String, String> = override.tokens
    when (param.name) {
        "shadows",
        "innerShadows" -> {
            val inner: Boolean = param.name == "innerShadows"
            val layers: List<PenpotShadow> = override.shadows.filter { it.isInner == inner }
            return shadowList(override, layers, inner, tokens)
        }
        "spacing" -> {
            val gapKey: String = targetStyle.spacing ?: return null
            val gap: Double = override.gap[gapKey] ?: 0.0
            if (gap == 0.0 && !generator.canDiffer(tokens[gapKey]))
                return "0.dp".also { writing.imports += PenpotComponentImports.Dp }
            return tokenReference(shape, tokens[gapKey], PenpotTokenKind.Dp, gapKey) {
                "${shape.prefix()}the gap ${gap.designNumber()} has no token: " +
                    generator.hints.apply(PenpotTokenHints.Kind.Spacing, gap)
            }
        }
    }
    return when (param.group) {
        "fill-group" -> {
            val fill: JsonObject? = override.fills.singleOrNull()
            val brush: Boolean = targetStyle.container == "Brush"
            val color: String? =
                when {
                    override.fills.size > 1 -> {
                        problem(
                            PenpotComponentRule.Unsupported,
                            "${shape.prefix()}it has ${override.fills.size} fills: " + "use one",
                        )
                        return null
                    }
                    fill == null -> "Color.Transparent"
                    fill.containsKey("gradient") ->
                        if (brush) return gradient(shape, override, fill)
                        else {
                            problem(
                                PenpotComponentRule.Unsupported,
                                "${shape.prefix()}it overrides the color of its " +
                                    "component with a gradient: use a color token",
                            )
                            return null
                        }
                    else ->
                        tokenReference(
                            shape,
                            tokens["fill"],
                            PenpotTokenKind.Color,
                            "fill",
                        ) {
                            "${shape.prefix()}the fill ${fill.text("color")} has no " +
                                "token: apply a color token to it"
                        } ?: return null
                }
            if (brush)
                "SolidColor($color)".also { writing.imports += PenpotComponentImports.SolidColor }
            else color
        }
        "stroke-group" -> {
            if (override.strokes.size > 1) {
                problem(
                    PenpotComponentRule.Unsupported,
                    "${shape.prefix()}it has ${override.strokes.size} strokes: use one",
                )
                return null
            }
            val stroke: JsonObject = override.strokes.singleOrNull() ?: return "null"
            val alignment: String = stroke.text("alignment").ifEmpty { "inner" }
            val alignments: Set<String> = borderAlignments(shape.component)
            if (alignments != setOf(alignment)) {
                problem(
                    PenpotComponentRule.Unsupported,
                    "${shape.prefix()}its stroke is `$alignment`, and the stroke of " +
                        "`${shape.component}` is " +
                        alignments.joinToString(" or ") { "`$it`" } +
                        ": give it the same alignment",
                )
                return null
            }
            val strokeStyle: String = strokeStyle(shape)
            if (stroke.strokeStyle != strokeStyle) {
                problem(
                    PenpotComponentRule.Unsupported,
                    "${shape.prefix()}its stroke is `${stroke.strokeStyle}`, and the " +
                        "stroke of `${shape.component}` is `$strokeStyle`: give it " +
                        "the same style, or add a variant to its component",
                )
                return null
            }
            borderStroke(shape, stroke, tokens, override.strokeWidthToken)
        }
        "radius-group" ->
            designShape(override, where = shape)
                ?: "RectangleShape"
                    .also { writing.imports += PenpotComponentImports.RectangleShape }
        else -> {
            writing.imports += PenpotComponentImports.PaddingValues
            paddingValues(shape, override.padding, PaddingKeys, "padding", tokens)
        }
    }
}
