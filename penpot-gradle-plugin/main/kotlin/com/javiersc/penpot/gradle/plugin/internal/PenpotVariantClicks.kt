package com.javiersc.penpot.gradle.plugin.internal

/**
 * A click, with the effects of [PenpotClickEffects] in the corners of [shapeExpression]. A
 * component that is clicked calls a nullable lambda, and it isn't clickable without it:
 * `combinedClickable`, `selectable` for one of several, as a tab, or `toggleable` for one that is
 * on or off, with its role for accessibility and the parameters of Compose. A layer inside with a
 * click interaction in Penpot is `clickable`. It goes before the decoration of the layer, whose
 * clip would cut the effects.
 */
internal fun PenpotVariantWriter.click(shape: PenpotShape, shapeExpression: String?): List<Call> {
    if (shape !== variant.root) return layerClick(shape, shapeExpression)
    val clickable: PenpotClickable = variant.facts.clickable ?: return emptyList()
    val (name: String, type: String) = callback(clickable)
    val lambda: String =
        param(
            shape,
            type = type,
            kind = ParamKind.Click,
            content = PenpotParameterContent.Callback,
            doc =
                if (clickable.isToggleable) {
                    "called with the new state on a click, or null if it isn't clickable."
                } else {
                    "called on a click, or null if it isn't clickable."
                },
            name = name,
            checkLayerName = false,
        ) ?: return emptyList()
    val role: Arg? =
        clickable.role?.let {
            writing.imports += PenpotComponentImports.Role
            Arg("role", "Role.$it")
        }
    val enabled: String =
        behavior(
                shape,
                "enabled",
                "Boolean",
                "true",
                PenpotParameterContent.Other,
                "if a click does something.",
            )
            ?.let {
                if (isDisabled) "false" else it
            } ?: return emptyList()
    val hasOptions: Boolean = !clickable.isSelectable && !clickable.isToggleable
    val options: List<Arg> =
        ClickOptions.filter { hasOptions }
            .map { option ->
                val parameter: String =
                    behavior(
                        shape,
                        option.name,
                        option.type,
                        option.default,
                        option.content,
                        option.doc,
                    ) ?: return emptyList()
                Arg(option.name, parameter)
            }
    val interactionSource: String = interactionSource(shape) ?: return emptyList()
    val function: String =
        when {
            clickable.isToggleable ->
                "toggleable".also { writing.imports += PenpotComponentImports.Toggleable }
            clickable.isSelectable ->
                "selectable".also { writing.imports += PenpotComponentImports.Selectable }
            else ->
                "combinedClickable"
                    .also { writing.imports += PenpotComponentImports.CombinedClickable }
        }
    val state: Arg? =
        when {
            clickable.isToggleable -> Arg("value", writing.selectedOf(variant).orEmpty())
            clickable.isSelectable -> Arg("selected", writing.selectedOf(variant).orEmpty())
            else -> null
        }
    val rises: Boolean = rises(writing.component.variants.map { it.root }, clickable)
    val source: String =
        if (!rises && hoverState == null) interactionSource
        else "clickSource".also { clickSources[it] = "$interactionSource ?: " }
    val arguments: List<Arg> =
        listOfNotNull(state, Arg("enabled", enabled), role) +
            options +
            Arg("interactionSource", source) +
            Arg("indication", ClickEffectsName) +
            Arg(if (clickable.isToggleable) "onValueChange" else "onClick", lambda)
    val call: Call =
        clickCall(
            shape = shape,
            shapeExpression = shapeExpression,
            isRow =
                clickable.isToggleable ||
                    clickable.isSelectable ||
                    writing.component.variants.none { it.root.horizontalSizing == "auto" },
            rises = rises,
            enabled = enabled,
            source = interactionSource,
            click = Call(function, arguments),
            lambda = lambda,
        )
    return listOfNotNull(
        accessibleName(shape),
        call,
        rise(source, enabled, shapeExpression).takeIf { rises },
    )
}

/**
 * A layer of a component with a click interaction in Penpot, a button, or that says what its click
 * is.
 */
internal fun PenpotVariantWriter.layerClick(
    shape: PenpotShape,
    shapeExpression: String?,
): List<Call> {
    val clicked: PenpotClickable = shape.clicked ?: return emptyList()
    val lambda: String =
        param(
            shape,
            type = "() -> Unit",
            kind = ParamKind.Click,
            content = PenpotParameterContent.LayerClick(shape.name),
            doc = "called on a click on `${shape.name}`.",
            name = "on ${shape.name} click",
        ) ?: return emptyList()
    writing.imports += PenpotComponentImports.Clickable
    val role: Arg? =
        clicked.role?.let {
            writing.imports += PenpotComponentImports.Role
            Arg("role", "Role.$it")
        }
    val rises: Boolean = rises(counterparts(shape), clicked)
    val source: String =
        if (!rises) "null"
        else "${shape.name} click source".toCamelName().also { clickSources[it] = "" }
    val enabled: String = (!isDisabled).toString()
    val call: Call =
        clickCall(
            shape = shape,
            shapeExpression = shapeExpression,
            isRow = shape.horizontalSizing != "auto",
            rises = rises,
            enabled = enabled,
            source = null,
            click =
                Call(
                    "clickable",
                    listOfNotNull(
                        Arg("enabled", enabled),
                        role,
                        Arg("interactionSource", source),
                        Arg("indication", ClickEffectsName),
                        Arg("onClick", lambda),
                    ),
                ),
        )
    return listOfNotNull(
        notFocusable(shape),
        clickSpaces[shape],
        accessibleName(shape),
        call,
        rise(source, enabled, shapeExpression).takeIf { rises },
    )
}

/**
 * What a clicked [shape] is for who can't see it, a parameter if a variant draws it without words,
 * as an arrow: see [PenpotAccessibleNames].
 */
internal fun PenpotVariantWriter.accessibleName(shape: PenpotShape): Call? {
    val isRoot: Boolean = shape === variant.root
    val same: List<PenpotShape> =
        if (isRoot) writing.component.variants.map { it.root }
        else
            writing.component.variants
                .flatMap { layers(it.root) }
                .filter { it.component == null || it.componentKind == PenpotComponentKind.Icon }
                .filter { it.name == shape.name }
    val isMarked: Boolean = isRoot && writing.facts.accessibleName != null
    if (!isMarked && same.all(generator::drawsWords)) return null
    val name: String =
        behavior(
            shape = shape,
            name = PenpotAccessibleNames.parameter(shape.name.takeIf { !isRoot }),
            type = "String?",
            default = "null",
            content = PenpotParameterContent.AccessibleName(shape.name.trim().takeIf { !isRoot }),
            doc = PenpotAccessibleNames.doc(shape.name.takeIf { !isRoot }),
        ) ?: return null
    writing.helpers += PenpotAccessibleNames.Helper
    writing.imports += PenpotAccessibleNames.Imports
    return Call(PenpotAccessibleNames.Function, listOf(Arg(null, name)))
}

/**
 * The [click] on [shape] with its effects: what they cover, and the colors under and over them.
 * With a [lambda] it is only clicked if it isn't null, and else it still has the effects of its
 * [source], as the ones of a calendar whose column is clicked.
 */
internal fun PenpotVariantWriter.clickCall(
    shape: PenpotShape,
    shapeExpression: String?,
    isRow: Boolean,
    rises: Boolean,
    enabled: String,
    source: String?,
    click: Call,
    lambda: String? = null,
): Call {
    writing.hasClick = true
    val same: List<PenpotShape> = counterparts(shape)
    val look: PenpotClickEffects.Look = generator.clickLook(same)
    val kind: PenpotClickEffects.Kind = look.kind
    val corners: String =
        when {
            kind == PenpotClickEffects.Kind.Circle -> "null"
            // A row without corners of its own has the ones of the effects
            kind == PenpotClickEffects.Kind.Around -> shapeExpression ?: "null"
            shapeExpression != null -> shapeExpression
            same.any(generator::isPainted) ->
                designShape(clickedCorners(shape))
                    ?: "RectangleShape"
                        .also { writing.imports += PenpotComponentImports.RectangleShape }
            else -> "null"
        }
    val code: String = buildString {
        appendLine("{ $ClickEffectsName ->")
        if (lambda != null) {
            appendLine("            if ($lambda == null) null")
            appendLine("            else")
        }
        val indent: String = if (lambda != null) "                " else "            "
        appendLine("${indent}Modifier.${click.function}(")
        click.arguments.forEach { appendLine("$indent    ${it.inline()},") }
        appendLine("$indent)")
        append("        }")
    }
    val effects =
        Call(
            function = PenpotClickEffects.click(generator.themePrefix),
            arguments =
                listOfNotNull(
                    Arg("enabled", enabled),
                    Arg("kind", PenpotClickEffects.kind(generator.themePrefix, kind)),
                    Arg("content", clickContent(shape)),
                    Arg("container", clickContainer(shape)),
                    Arg("shape", corners),
                    Arg("isRow", "true").takeIf {
                        isRow && kind == PenpotClickEffects.Kind.Around
                    },
                    *look.flags.map { Arg(it, "true") }.toTypedArray(),
                    Arg("rises", "true").takeIf { rises },
                    source?.let { Arg("source", it) },
                    // A branch of a `when` with braces would be a block
                    Arg("click", if (writing.sealed == null) code else "($code)"),
                ),
            isBlock = true,
        )
    return Call("then", listOf(Arg(null, call = effects)))
}

/** The shadow of a button that rises on a hover, under its background. */
internal fun PenpotVariantWriter.rise(
    source: String,
    enabled: String,
    shapeExpression: String?,
): Call =
    Call(
        "then",
        listOf(
            Arg(
                null,
                call =
                    Call(
                        PenpotClickEffects.rise(generator.themePrefix),
                        listOf(
                            Arg(null, source),
                            Arg("enabled", enabled),
                            Arg(
                                "shape",
                                shapeExpression
                                    ?: "RectangleShape"
                                        .also {
                                            writing.imports += PenpotComponentImports.RectangleShape
                                        },
                            ),
                        ),
                    ),
            )
        ),
    )

/**
 * If the clicked [layers], the ones of each variant, are a button with a solid fill that stands out
 * of the surface and no stroke, which rises on a hover: a shade over its color wouldn't be seen.
 * One that has a selected state is an option, and one with almost the color of the surface, as a
 * chip, shows the shade as the other layers.
 */
internal fun PenpotVariantWriter.rises(
    layers: List<PenpotShape>,
    clickable: PenpotClickable,
): Boolean =
    clickable == PenpotClickable.Button &&
        writing.selectedVariant == null &&
        layers.all { layer ->
            val fill: String? = layer.tokens["fill"]
            layer.strokes.isEmpty() &&
                layer.fills.none { it.containsKey("gradient") } &&
                fill != null &&
                !generator.themes.canBeTranslucent(fill) &&
                standsOut(fill)
        }

/** The color token [fill] is seen over the surface in every theme. */
internal fun PenpotVariantWriter.standsOut(fill: String): Boolean {
    val surface: String = PenpotClickEffects.Token.Backdrop.token
    val contrast: Double = generator.themes.contrast(fill, surface) ?: return true
    return contrast >= FilledContrast
}

/** [shape] in each variant that only differs in its state, by its name. */
internal fun PenpotVariantWriter.counterparts(shape: PenpotShape): List<PenpotShape> =
    if (shape === variant.root) generator.stateVariants(writing.component, variant).map { it.root }
    else
        generator
            .stateVariants(writing.component, variant)
            .flatMap { layers(it.root) }
            .filter { it.component == null && it.name == shape.name }
            .ifEmpty { listOf(shape) }

/**
 * The layer whose corners the effects of a click on [shape] have: its own ones, or the ones of the
 * most similar variant that has them and only differs in its state, first a selected one, as the
 * option of a menu that only has a background once it is selected. Another kind of the component,
 * as a plain checkbox beside a pill one, keeps its own.
 */
internal fun PenpotVariantWriter.clickedCorners(shape: PenpotShape = variant.root): PenpotShape {
    val isClicked: Boolean =
        if (shape === variant.root) variant.facts.clickable != null else shape.clicked != null
    val isOwn: Boolean = hasCorners(shape) || shape.fills.isNotEmpty() || shape.strokes.isNotEmpty()
    if (!isClicked || isOwn) return shape
    return generator
        .stateVariants(writing.component, variant)
        .flatMap { other ->
            val layers: List<PenpotShape> =
                if (shape === variant.root) listOf(other.root)
                else layers(other.root).filter { it.name == shape.name }
            layers.filter(::hasCorners).map { other to it }
        }
        .maxByOrNull { (other, _) ->
            val same: Int =
                other.properties.count { (key, value) ->
                    variant.properties[key] == value
                }
            same * 2 + if (writing.isSelected(other)) 1 else 0
        }
        ?.second ?: shape
}

/**
 * The color of the content of a clicked [shape], which is the one of its effects: the one of its
 * largest text, or of its first icon.
 */
internal fun PenpotVariantWriter.clickContent(shape: PenpotShape): String {
    fun inside(layer: PenpotShape): List<PenpotShape> =
        if (layer.isHidden) emptyList() else listOf(layer) + layer.children.flatMap(::inside)
    val layers: List<PenpotShape> = inside(shape)
    fun PenpotShape.number(key: String): Double =
        textStyles.firstOrNull()?.get(key)?.toDoubleOrNull() ?: 0.0
    val text: PenpotShape? =
        layers
            .filter { it.type == "text" && it.component == null }
            .filter { it.tokens["fill"] != null }
            .sortedWith(
                compareByDescending<PenpotShape> { it.number("fontSize") }
                    .thenByDescending { it.number("fontWeight") }
            )
            .firstOrNull()
    val icon: PenpotShape? = layers.firstOrNull {
        it.componentKind == PenpotComponentKind.Icon &&
            it.colors.singleOrNull()?.startsWith("#") == false
    }
    val (layer: PenpotShape, token: String) =
        text?.let { it to it.tokens.getValue("fill") }
            ?: icon?.let { it to it.colors.single() }
            ?: (shape to OnSurface)
    if (layer === shape && layer.type != "text" && layer.component == null) {
        writing.imports += PenpotComponentImports.Color
        return if (OnSurface in generator.tokensByName) themeReference(OnSurface)
        else "Color.Unspecified"
    }
    val color: String =
        tokenReference(layer, token, PenpotTokenKind.Color, "fill") ?: return "Color.Unspecified"
    return layerColor(layer, color)
}

/** The color of the background of a clicked [shape], under its effects. */
internal fun PenpotVariantWriter.clickContainer(shape: PenpotShape): String {
    if (shape === variant.root && writing.style.container == "Color") return "containerColor"
    writing.imports += PenpotComponentImports.Color
    val fill: String? = shape.tokens["fill"].takeIf { shape.type != "text" }
    return when {
        shape.component != null || shape.fills.isEmpty() -> "Color.Transparent"
        fill == null || shape.fills.any { it.containsKey("gradient") } -> "Color.Unspecified"
        else ->
            tokenReference(shape, fill, PenpotTokenKind.Color, "fill")?.let {
                layerColor(shape, it)
            } ?: "Color.Unspecified"
    }
}

/** The name and the type of the lambda of a [clickable], which is null without a click. */
internal fun PenpotVariantWriter.callback(clickable: PenpotClickable): Pair<String, String> =
    if (clickable.isToggleable) "onCheckedChange" to "((Boolean) -> Unit)?"
    else "onClick" to "(() -> Unit)?"

internal fun PenpotVariantWriter.interactionSource(shape: PenpotShape): String? =
    behavior(
        shape,
        name = "interactionSource",
        type = "MutableInteractionSource?",
        default = "null",
        content = PenpotParameterContent.Other,
        doc = "the presses, the focus and the other interactions, to react to them.",
    )
