package com.javiersc.penpot.gradle.plugin.internal

/** The `@glow` of [shape], in the annotation of the main or in its name. */
internal fun PenpotVariantWriter.glowOf(shape: PenpotShape): PenpotGlow? =
    when {
        shape === variant.root -> writing.marks.glow
        shape.component != null -> PenpotMarks.ofCopy(shape.copyMarks).glow
        else -> PenpotMarks.ofLayer(shape.layerMarks).glow
    }

/** The drop shadows of a picture, [shape], or its [glowOf], with the corners of its copy. */
internal fun PenpotVariantWriter.pictureShadows(
    shape: PenpotShape,
    shapeExpression: String?,
    isCropped: Boolean,
): List<Call> {
    val glow: PenpotGlow? = glowOf(shape)
    val drop: List<PenpotShadow> = shape.shadows.filterNot { it.isInner }
    if (glow == null && drop.isEmpty() && !generator.hasTokenShadow(shape, inner = false)) {
        return emptyList()
    }
    val outline: String =
        shapeExpression
            ?: "RectangleShape".also { writing.imports += PenpotComponentImports.RectangleShape }
    if (glow != null) {
        return listOfNotNull(pictureGlow(shape, glow, outline, isCropped))
    }
    val shadows: String = shadowList(shape, drop, inner = false)
    return listOf(dropShadowsCall(outside = false, outline, shadows))
}

/**
 * The [glow] of the picture of [shape], which is itself or the only one in it, with the drop
 * shadows of the design, whose color isn't used: see [PenpotPictureGlow].
 */
internal fun PenpotVariantWriter.pictureGlow(
    shape: PenpotShape,
    glow: PenpotGlow,
    outline: String,
    crops: Boolean,
): Call? {
    val mark: String = PenpotMarks.said(PenpotMarks.Glow, glow.value)
    val what = "${shape.what()} is `$mark`"
    val drop: List<PenpotShadow> = shape.shadows.filterNot { it.isInner }
    val takesShadows: Boolean = shape === variant.root && writing.style.shadows
    if (!takesShadows && drop.isEmpty() && !generator.hasTokenShadow(shape, inner = false)) {
        problem(
            PenpotComponentRule.Annotations,
            "$what, and it has no drop shadow, which gives the glow its offset, blur " +
                "and opacity: add one to it, or remove it",
        )
        return null
    }
    fun pictures(layer: PenpotShape): List<PenpotShape> =
        if (generator.isPicture(layer)) listOf(layer)
        else if (layer.component != null) emptyList() else layer.children.flatMap(::pictures)
    val pictures: List<PenpotShape> =
        pictures(shape).filter {
            it !in blurredCopies &&
                (it.component == null || it.componentKind != PenpotComponentKind.Icon)
        }
    val picture: PenpotShape? = pictures.singleOrNull()
    if (picture == null) {
        val found: String =
            if (pictures.isEmpty()) "it has no picture"
            else "it has the pictures " + pictures.joinToString(" and ") { "`${it.name}`" }
        problem(
            PenpotComponentRule.Annotations,
            "$what, and $found: say it in the picture that glows, " +
                "with its shadow, or remove it",
        )
        return null
    }
    if (generator.maskOf(picture) != null) {
        problem(
            PenpotComponentRule.Unsupported,
            "$what, and its image, `${picture.component}`, is a mask, which the theme " +
                "paints with one color: remove it, and apply a shadow token to it",
        )
        return null
    }
    glowPictures += picture
    if (isOptionalPicture(picture)) nullableLayers += picture
    val painter: String = painterParam(picture, ::pictureDoc) ?: return null
    val design: PenpotCode = writing.written {
        shadowList(shape, drop, inner = false, ofPicture = true)
    }
    if (takesShadows) {
        styleDefault("shadows") { design.code.also { writing.imports += design.imports } }
    }
    writing.imports += PenpotPictureGlow.Imports
    writing.helpers += PenpotPictureGlow.RememberImageColor
    writing.helpers += PenpotPictureGlow.helper("private", generator.themePrefix)
    writing.sharedFiles += PenpotSharedFile.PictureGlow
    return Call(
        PenpotPictureGlow.Function,
        listOf(
            Arg("image", painter),
            Arg("shape", outline),
            Arg(
                "shadows",
                if (takesShadows) "shadows" else styled(shape, PenpotLayerStyle.Glow, design.code),
            ),
            Arg("reflects", "${glow == PenpotGlow.Reflection}"),
            Arg("crops", "$crops"),
        ),
    )
}

/** The edges of a layer with a background for the effects of the clicks inside it. */
internal fun PenpotVariantWriter.clickBounds(shape: PenpotShape, shapeExpression: String?): Call? {
    if (!generator.isAnythingClicked || !generator.isSeen(shape)) return null
    if (shape.children.none(generator::mayHaveClicks)) return null
    writing.hasClick = true
    return Call(
        PenpotClickEffects.bounds(generator.themePrefix),
        listOfNotNull(shapeExpression?.let { Arg("shape", it) }),
    )
}

/**
 * Cuts the fill of a layer and the layers over it to [clip] once, as Penpot: a fill cut to the same
 * corners as a photo over it would show at their antialiased edge, as a thin ring, as each one is
 * cut on its own. They are drawn in an offscreen layer, which the outline of the shape cuts.
 */
internal fun PenpotVariantWriter.clipOnce(clip: String): Call {
    writing.imports += ClipOnceImports
    writing.helpers += ClipOnce
    return Call("clipOnce", listOf(Arg(null, clip)))
}

/**
 * A layer blur, as Haze's blur of the content of the layer, which spreads out of its bounds as
 * Penpot's does. Penpot blurs with a Gaussian of deviation σ, its value, and Haze, as Compose's
 * `BlurEffect`, with σ = 0.57735 × radius + 0.5, so the radius is (σ − 0.5) / 0.57735.
 */
internal fun PenpotVariantWriter.blur(shape: PenpotShape, blur: PenpotBlur): Call? {
    if (blur.type != LayerBlur) {
        problem(
            PenpotComponentRule.Unsupported,
            "${shape.prefix()}the blur `${blur.type}` is not supported: use a layer " +
                "blur, or remove it",
        )
        return null
    }
    if (blur.value <= 0.0) return null
    val radius: Double = ((blur.value - BlurSigmaOffset) / BlurSigmaScale).coerceAtLeast(0.0)
    val value: String = blur.value.designNumber()
    val name = "LayerBlur${value.replace(".", "_")}"
    writing.imports += HazeBlurImports
    writing.helpers +=
        """
        |/** Penpot's layer blur $value, a Gaussian of σ $value: Haze's radius ${radius.designNumber()}. */
        |private val $name: HazeBlurStyle = HazeBlurStyle {
        |    blurRadius(${radius.designNumber()}.dp)
        |    noiseFactor(0f)
        |    colorEffects(emptyList())
        |    blurredEdgeTreatment(BlurredEdgeTreatment.Unbounded)
        |}
        |"""
            .trimMargin()
    return Call(
        "hazeBlur",
        listOf(Arg("input", "HazeInput.Content"), Arg("style", name)),
    )
}

/**
 * A shadow without a token: `Shadow(…)` with its values. Penpot's blur is the blur radius, as in
 * the shadow tokens.
 */
internal fun PenpotVariantWriter.shadow(
    shape: PenpotShape,
    layer: PenpotShadow,
    ofPicture: Boolean = false,
): String? {
    // Compose shrinks a rectangle and equal corners by a negative spread, not a path
    val corners: List<Double> = RadiusKeys.map { shape.radius[it] ?: 0.0 }
    if (
        !layer.isInner && layer.spread < 0 && shape.type != "circle" && corners.distinct().size > 1
    ) {
        problem(
            PenpotComponentRule.Unsupported,
            "${shape.prefix()}its drop shadow has the spread ${layer.spread.designNumber()} " +
                "and corners that aren't equal, which Compose doesn't shrink: give it " +
                "equal corners, or a spread of 0 or more",
        )
        return null
    }
    if (ofPicture) {
        writing.imports += PenpotPictureGlow.shadowImports(layer)
        return PenpotPictureGlow.shadow(layer)
    }
    val color: String =
        rawColor(layer.color, layer.opacity)
            ?: run {
                problem(
                    PenpotComponentRule.Unsupported,
                    "${shape.prefix()}the shadow color `${layer.color}` is not a " +
                        "color: set one",
                )
                return null
            }
    writing.imports +=
        listOf(
            PenpotComponentImports.Shadow,
            PenpotComponentImports.Color,
            PenpotComponentImports.Dp,
        )
    val arguments: MutableList<String> =
        mutableListOf("radius = ${dp(layer.blur)}", "color = $color")
    if (layer.spread != 0.0) arguments += "spread = ${dp(layer.spread)}"
    if (layer.offsetX != 0.0 || layer.offsetY != 0.0) {
        writing.imports += PenpotComponentImports.DpOffset
        arguments += "offset = DpOffset(${dp(layer.offsetX)}, ${dp(layer.offsetY)})"
    }
    return "Shadow(${arguments.joinToString()})"
}

internal fun PenpotVariantWriter.dp(value: Double): String =
    if (value < 0) "(${value.designNumber()}).dp" else "${value.designNumber()}.dp"

/**
 * `listOf(…)` of the shadow [layers] of [shape], the top one first: its shadow token, which is one
 * shadow, or a `Shadow(…)` for each layer; `emptyList()` without layers. The ones [ofPicture] take
 * its color, so they are without the one of the design.
 */
internal fun PenpotVariantWriter.shadowList(
    shape: PenpotShape,
    layers: List<PenpotShadow>,
    inner: Boolean,
    tokens: Map<String, String> = shape.tokens,
    ofPicture: Boolean = false,
): String {
    val token: String? = tokens["shadow"]
    if (layers.isEmpty() && !generator.hasTokenShadow(shape, inner)) return "emptyList()"
    if (token != null && generator.isShadowLayers(token)) {
        tokenReference(shape, token, PenpotTokenKind.Shadow, "shadow")?.let {
            return if (inner) "$it.inner" else "$it.drop"
        }
    }
    if (token != null && shape.shadows.all { it.isInner == inner }) {
        tokenReference(shape, token, PenpotTokenKind.Shadow, "shadow")?.let {
            return "listOf($it)"
        }
    }
    writing.imports += PenpotComponentImports.Shadow
    return layers
        .mapNotNull { shadow(shape, it, ofPicture) }
        .joinToString(prefix = "listOf(", postfix = ")")
}

/** The call that draws one drop or [inner] shadow. */
internal fun PenpotVariantWriter.shadowCall(
    inner: Boolean,
    shapeExpression: String,
    shadow: String,
): Call {
    writing.imports +=
        if (inner) PenpotComponentImports.InnerShadow else PenpotComponentImports.DropShadow
    return Call(
        if (inner) "innerShadow" else "dropShadow",
        listOf(Arg("shape", shapeExpression), Arg("shadow", shadow)),
    )
}

/**
 * The call that draws the drop [shadows], of a component that takes them by default, a private
 * helper that draws a list of shadows, the top one last. With [outside], it draws them only out of
 * the outline, as Compose's `dropShadow` also paints the area under the layer.
 */
internal fun PenpotVariantWriter.dropShadowsCall(
    outside: Boolean,
    shapeExpression: String,
    shadows: String = "shadows",
): Call {
    if (!outside) {
        writing.imports +=
            listOf(
                PenpotComponentImports.Modifier,
                PenpotComponentImports.Shadow,
                PenpotComponentImports.Shape,
            )
        writing.imports += PenpotComponentImports.DropShadow
        writing.helpers += shadowsHelper("drop")
        return Call(
            "dropShadows",
            listOf(Arg(null, shapeExpression), Arg(null, shadows)),
        )
    }
    writing.imports += OuterDropShadowsImports
    writing.helpers += OuterDropShadows
    return Call(
        "outerDropShadows",
        listOf(Arg(null, shapeExpression), Arg(null, shadows)),
    )
}

/** The call that draws the inner [shadows], as [dropShadowsCall] the drop ones. */
internal fun PenpotVariantWriter.innerShadowsCall(
    shapeExpression: String,
    shadows: String = "innerShadows",
): Call {
    writing.imports +=
        listOf(
            PenpotComponentImports.Modifier,
            PenpotComponentImports.Shadow,
            PenpotComponentImports.Shape,
        )
    writing.imports += PenpotComponentImports.InnerShadow
    writing.helpers += shadowsHelper("inner")
    return Call("innerShadows", listOf(Arg(null, shapeExpression), Arg(null, shadows)))
}

/** The helper that draws a list of shadows of a [kind], `drop` or `inner`. */
internal fun PenpotVariantWriter.shadowsHelper(kind: String): String =
    """
    |/** Draws the $kind [shadows] of [shape], as Penpot: the first one on top. */
    |private fun Modifier.${kind}Shadows(shape: Shape, shadows: List<Shadow>): Modifier =
    |    shadows.asReversed().fold(this) { modifier, shadow -> modifier.${kind}Shadow(shape, shadow) }
    |"""
        .trimMargin()
