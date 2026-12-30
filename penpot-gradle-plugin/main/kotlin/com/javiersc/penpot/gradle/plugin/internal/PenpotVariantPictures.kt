package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/** The style of a text: its typography token with its color and alignment. */
internal fun PenpotVariantWriter.textStyle(shape: PenpotShape): TextStyleCall? {
    val styles: List<Map<String, String>> = shape.textStyles
    if (styles.size > 1) {
        problem(
            PenpotComponentRule.Unsupported,
            "${shape.what()} mixes ${styles.size} text styles: use one style per " + "text layer",
        )
    }
    val style: Map<String, String> = styles.firstOrNull().orEmpty()
    val typography: String? =
        token(shape, key = "typography", kind = PenpotTokenKind.Typography) {
            "${shape.what()} has no typography token: apply one"
        }
    val color: String? =
        token(shape, key = "fill", kind = PenpotTokenKind.Color) {
                "${shape.what()} color${style["fill"]?.let { " $it" }.orEmpty()} has " +
                    "no token: " +
                    generator.hints.applyColor(style["fill"]?.toString(), to = "its fill")
            }
            ?.let { stateColor(shape, layerColor(shape, it)) }
            ?.let { styled(shape, PenpotLayerStyle.Color, it) }
    style["textTransform"]
        ?.takeUnless { it.isEmpty() || it == "none" }
        ?.let { transform ->
            problem(
                PenpotComponentRule.Tokens,
                "${shape.what()} has the text transform `$transform`, which no token " +
                    "has: write the text as it is shown",
            )
        }
    val decoration: String? = style["textDecoration"]?.takeUnless(String::isEmpty)
    val ofToken: Set<String> =
        if (typography == null) emptySet()
        else shape.tokens["typography"]?.let(generator.themes::textDecorations).orEmpty()
    // The code draws the one of the token
    if (decoration != null && decoration !in ofToken) {
        if (decoration != "none") {
            problem(
                PenpotComponentRule.Tokens,
                "${shape.what()} has the text decoration `$decoration`, which its " +
                    "typography token doesn't have: remove it, or apply a token with it",
            )
        } else if (ofToken.isNotEmpty()) {
            problem(
                PenpotComponentRule.Tokens,
                "${shape.what()} has no text decoration, and its typography token has " +
                    "`${ofToken.joinToString()}`: apply the token again, or another one",
            )
        }
    }
    if (typography == null || color == null) return null
    val copyArguments: MutableList<Arg> = mutableListOf(Arg("color", color))
    val align: String? = generator.alignment(shape)
    if (align != null) writing.imports += PenpotComponentImports.TextAlign
    // The style that a copy gives to the text has its alignment too
    val textStyle: String =
        styleParameter(shape, PenpotLayerStyle.Text)?.let { parameter ->
            val design: String = align?.let { "$typography.copy(textAlign = $it)" } ?: typography
            "($parameter ?: $design)"
        }
            ?: typography.also {
                align?.let { copyArguments += Arg("textAlign", it) }
            }
    return TextStyleCall(Call("$textStyle.copy", copyArguments), color)
}

/**
 * `contentColor` for the color of a text or an icon when the component takes it, with [token] as
 * its default; else [token].
 */
internal fun PenpotVariantWriter.contentColor(token: String): String {
    if (!writing.style.contentColor) return token
    styleDefault("contentColor") { token }
    return "contentColor"
}

/**
 * The color of a text, an icon or a fill whose token is [token]: the parameter of its layer if a
 * copy of the component overrides it, as `iconColor`, with the design's as its default, else the
 * [contentColor] of a text or an icon, or the token.
 */
internal fun PenpotVariantWriter.layerColor(shape: PenpotShape, token: String): String {
    val isContent: Boolean = shape.type == "text" || shape.component != null
    val color: String = if (isContent) contentColor(token) else token
    if (shape.name !in writing.style.layerColors) return color
    val name: String = layerColorName(shape.name)
    styleDefault(name) { color }
    return name
}

internal fun PenpotVariantWriter.photo(
    shape: PenpotShape,
    parent: Parent,
    parentShape: PenpotShape?,
): Call? {
    val modifiers: MutableList<Call> = mutableListOf()
    modifiers += coverOrPlacement(shape, parent, parentShape)
    modifiers += if (shape.component == null) effects(shape) else copyEffects(shape)
    val shapeExpression: String? = shapeOf(shape)
    // Penpot crops the image of a fill to its layer, and the copy of a drawing only
    // with
    // the proportion lock: without it, the copy of another proportion is stretched. A
    // blurred copy is cropped as its picture
    val isCropped: Boolean =
        listOfNotNull(shape, blurredCopies[shape]).any {
            it.component == null || it.proportionLock || it in generator.coverPictures
        } || covers(shape, parent, parentShape) || cropOf(shape) != null
    val isStretched: Boolean = !isCropped && isStretched(shape)
    modifiers += pictureShadows(shape, shapeExpression, isCropped || isStretched)
    if (shapeExpression != null) {
        writing.imports += PenpotComponentImports.Clip
        modifiers += Call("clip", listOf(Arg(null, shapeExpression)))
    }
    pictureHover(shape)?.let { modifiers += it }
    // The theme paints a mask, so the caller only gives its shape
    val mask: MaskPaint? =
        generator.maskOf(shape)?.let { maskPaint(shape, it, shapeExpression) ?: return null }
    mask?.let { modifiers += it.modifiers }
    val painter: String =
        painterParam(shape) { picture -> mask?.doc(picture) ?: pictureDoc(picture) } ?: return null
    writing.imports += listOf(PenpotComponentImports.Image, PenpotComponentImports.Painter)
    val arguments: MutableList<Arg> =
        mutableListOf(Arg("painter", painter), Arg("contentDescription", "null"))
    if (mask != null) {
        writing.imports += PenpotComponentImports.ColorFilter
        arguments += Arg("colorFilter", "ColorFilter.tint(${mask.color})")
    }
    if (isCropped) {
        cropOf(shape)
            ?.takeIf { it != 0.0 to 0.0 }
            ?.let { (x, y) ->
                writing.imports += PenpotComponentImports.BiasAlignment
                arguments += Arg("alignment", "BiasAlignment(${bias(x)}, ${bias(y)})")
            }
        writing.imports += PenpotComponentImports.ContentScale
        arguments += Arg("contentScale", "ContentScale.Crop")
    } else if (isStretched) {
        writing.imports += PenpotComponentImports.ContentScale
        arguments += Arg("contentScale", "ContentScale.FillBounds")
    }
    return Call(function = "Image", arguments = arguments, modifiers = modifiers)
}

/** The side from which the copy of a drawing crops it, null if it doesn't. */
internal fun PenpotVariantWriter.cropOf(shape: PenpotShape): Pair<Double, Double>? {
    val drawn: JsonObject = shape.drawn ?: return null
    val width: Double = shape.mainWidth?.takeIf { it > 0.0 } ?: return null
    val height: Double = shape.mainHeight?.takeIf { it > 0.0 } ?: return null
    return PenpotDrawnPicture.crop(drawn, shape.width, shape.height, width / height)
}

internal fun PenpotVariantWriter.bias(value: Double): String =
    "${kotlin.math.round(value * 100) / 100}f".replace(".0f", "f")

/** If the copy of a drawing has another proportion than its main. */
internal fun PenpotVariantWriter.isStretched(shape: PenpotShape): Boolean {
    val width: Double = shape.mainWidth?.takeIf { it > 0.0 } ?: return false
    val height: Double = shape.mainHeight?.takeIf { it > 0.0 } ?: return false
    return kotlin.math.abs(shape.width / width * height - shape.height) > SizeTolerance
}

/**
 * The colors of the theme for the [mask] of the image of [shape]: the background and the border of
 * its board as modifiers, after its clip to [shapeExpression].
 */
internal fun PenpotVariantWriter.maskPaint(
    shape: PenpotShape,
    mask: PenpotMask,
    shapeExpression: String?,
): MaskPaint? {
    val what = "${shape.prefix()}its image, `${shape.component}`, is a mask, and"
    val color: String =
        tokenReference(shape, mask.color, PenpotTokenKind.Color, "fill") ?: return null
    val modifiers: MutableList<Call> = mutableListOf()
    val background: String? =
        mask.background?.let {
            tokenReference(shape, it, PenpotTokenKind.Color, "fill") ?: return null
        }
    if (background != null) {
        writing.imports += PenpotComponentImports.Background
        modifiers += Call("background", listOf(Arg("color", background)))
    }
    val border: String? =
        mask.border
            ?.takeUnless { shape.hidesStroke }
            ?.let { stroke ->
                val width: String =
                    tokenReference(
                        shape,
                        stroke.widthToken,
                        PenpotTokenKind.Dp,
                        "strokeWidth",
                    ) {
                        "$what the width of its stroke has no token: apply a border token"
                    } ?: return null
                val borderColor: String =
                    tokenReference(
                        shape,
                        stroke.paint.token,
                        PenpotTokenKind.Color,
                        "strokeColor",
                    ) ?: return null
                val outline: String =
                    shapeExpression
                        ?: "RectangleShape"
                            .also {
                                writing.imports += PenpotComponentImports.RectangleShape
                            }
                writing.imports += PenpotComponentImports.Border
                modifiers +=
                    Call(
                        "border",
                        listOf(
                            Arg("width", width),
                            Arg("color", borderColor),
                            Arg("shape", outline),
                        ),
                    )
                borderColor
            }
    return MaskPaint(color, background, border, modifiers)
}

/**
 * A copy of an icon component: an `ImageVector` parameter, tinted with the color token of the copy.
 */
internal fun PenpotVariantWriter.icon(
    shape: PenpotShape,
    crop: Boolean,
    modifiers: List<Call>,
    what: String = "",
): Call? {
    val component: String = shape.component.orEmpty()
    val color: String? = shape.colors.singleOrNull()
    if (shape.colors.size > 1) {
        problem(
            PenpotComponentRule.Icons,
            "${shape.what()}, the icon `$component`, has the colors " +
                "${shape.colors.joinToString { "`$it`" }}, and an icon has one: apply " +
                "one color token to its drawing",
        )
        return null
    }
    if (!checkDrawing(shape)) return null
    if (color == null || color.startsWith("#")) {
        val value: String = color?.let { " $it" }.orEmpty()
        problem(
            PenpotComponentRule.Tokens,
            "${shape.what()}: the color$value of the icon `$component` has no token: " +
                "apply a color token to its drawing",
        )
        return null
    }
    val tint: String =
        tokenReference(shape, color, PenpotTokenKind.Color, "fill")?.let {
            val design: String = stateColor(shape, layerColor(shape, it))
            styled(shape, PenpotLayerStyle.Color, design)
        } ?: return null
    val icon: String =
        param(
            shape,
            type = "ImageVector",
            kind = ParamKind.Value,
            content = PenpotParameterContent.Icon(layerPath(shape)),
            doc = "the icon of `${layerPath(shape)}`, a copy of `${shape.component}`" + "$what.",
            name = ownName(shape, "icon"),
        ) ?: return null
    val designStroke: String = iconStroke(shape, crop) ?: return null
    val copiedStroke: String? = styleParameter(shape, PenpotLayerStyle.Stroke)
    val stroke: String =
        if (copiedStroke == null) designStroke
        else "$copiedStroke ?: ${designStroke.ifEmpty { UnspecifiedDp }}"
    val hasOwnStroke: Boolean = stroke.isNotEmpty()
    val size: List<Call> = modifiers.filter { it.function in SizeFunctions }
    drawnIcons[icon] =
        DrawnIcon(
            shape = shape,
            color = tint,
            size = size,
            stroke = stroke.takeIf { hasOwnStroke },
            styles = iconStyles(shape, size),
        )
    writing.imports += PenpotComponentImports.ImageVector
    if (!crop) {
        writing.hasIcon = true
        if (hasOwnStroke && shape.iconStroke?.token == null)
            writing.imports += PenpotComponentImports.Dp
        val arguments: List<Arg> =
            listOfNotNull(
                Arg("imageVector", icon),
                Arg("tint", tint),
                Arg("stroke", stroke).takeIf { hasOwnStroke },
            )
        return Call(generator.iconFunction, arguments, modifiers = modifiers)
    }
    // `Image` crops it to its bounds
    writing.imports +=
        listOf(
            PenpotComponentImports.Image,
            PenpotComponentImports.ContentScale,
            PenpotComponentImports.ColorFilter,
        )
    val arguments: List<Arg> =
        listOf(
            Arg("imageVector", icon),
            Arg("contentDescription", "null"),
            Arg("contentScale", "ContentScale.Crop"),
            Arg("colorFilter", "ColorFilter.tint($tint)"),
        )
    return Call(function = "Image", arguments = arguments, modifiers = modifiers)
}

/**
 * The stroke of the copy of an icon, [shape], as `1.dp` or its token: empty if it is the one that
 * its size gives it, or null with a problem if it can't be drawn.
 */
internal fun PenpotVariantWriter.iconStroke(shape: PenpotShape, crop: Boolean): String? {
    val stroke: PenpotIconStroke = shape.iconStroke ?: return ""
    val reason: String? =
        when {
            stroke.unsupported != null ->
                "it has ${stroke.unsupported}: give it one stroke, centered"
            crop -> "its board crops it: remove its proportion lock"
            else -> null
        }
    if (reason != null) {
        problem(
            PenpotComponentRule.Icons,
            "${shape.what()}: the stroke ${stroke.width.designNumber()} of the icon " +
                "`${shape.component}` isn't in proportion to its size, and can't be " +
                "drawn, as $reason",
        )
        return null
    }
    return if (stroke.token == null) dp(stroke.width)
    else tokenReference(shape, stroke.token, PenpotTokenKind.Dp, "strokeWidth")
}

/** If the copy of an icon has its drawing, else it is another icon. */
internal fun PenpotVariantWriter.checkDrawing(copy: PenpotShape): Boolean {
    if (!copy.isRedrawn) return true
    problem(
        PenpotComponentRule.Icons,
        "${copy.what()} changes the drawing of the icon `${copy.component}`, as its " +
            "fill or its stroke: add an icon with that drawing and use it",
    )
    return false
}
