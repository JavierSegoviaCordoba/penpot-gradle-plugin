package com.javiersc.penpot.gradle.plugin.internal

internal fun PenpotVariantWriter.node(
    shape: PenpotShape,
    parent: Parent,
    parentShape: PenpotShape?,
): Call? {
    if (shape === variant.root) return drawn(shape, parent, parentShape)
    layerNames += shape.name.trim()
    return drawn(shape, parent, parentShape)
        ?.let { hoveredCopy(shape, lifted(shape, it)) }
        .also { layerNames.removeAt(layerNames.lastIndex) }
}

internal fun PenpotVariantWriter.drawn(
    shape: PenpotShape,
    parent: Parent,
    parentShape: PenpotShape?,
): Call? {
    if (isErrorText(shape) && shape.isHidden) return errorText(shape, parent, parentShape)
    if (isOfOtherVariants(shape)) return null
    val before: Int = params.size
    if (shape !== variant.root) checkOptional(shape)
    val call: Call? =
        when {
            shape !== variant.root && shape.name.trim().endsWith(SlotMark) ->
                markedSlot(shape, parent, parentShape)
            shape === visibilityLayer ->
                layer(shape, parent, parentShape)?.let { visibilityToggle(shape, it) }
            else -> layer(shape, parent, parentShape)
        }
    checkSaid(shape, before)
    val condition: String =
        conditions[shape] ?: generator.croppingPhoto(shape)?.let(conditions::get) ?: return call
    // Nothing is drawn without it, so it has no space, nor a gap
    return call?.let { Call("if ($condition)", children = listOf(it)) }
}

/**
 * [shape] is hidden in this variant, another variant draws it, and no copy changes that, as the
 * photo of a person in the variant without a person: this variant doesn't have it, so it isn't an
 * optional parameter of it, and it stays one that the others need.
 */
internal fun PenpotVariantWriter.isOfOtherVariants(shape: PenpotShape): Boolean {
    val name: String = shape.name.trim()
    if (!shape.isHidden || !generator.hasOwnParameter(shape)) return false
    val isChanged: Boolean =
        name in generator.hiddenLayers[writing.component.name].orEmpty() ||
            generator.copiesByComponent[writing.component.name].orEmpty().any { copy ->
                copy.layers.any { it.isShown && it.name.trim() == name }
            }
    if (isChanged) return false
    fun draws(board: PenpotShape): Boolean =
        board.children.any { child ->
            !child.isHidden && (child.name.trim() == name || draws(child))
        }
    return writing.component.variants.any { draws(it.root) }
}

/**
 * Makes [shape] optional if a copy of the component hides it, see [hiddenLayers], or if the main
 * hides it, [PenpotShape.isHidden], and only the copies that show it draw it: then it is left out
 * by default, as a null text or a false `show` flag.
 */
internal fun PenpotVariantWriter.checkOptional(shape: PenpotShape) {
    val name: String = shape.name.trim()
    val isHidden: Boolean = shape.isHidden
    if (!isHidden && name !in generator.hiddenLayers[writing.component.name].orEmpty()) return
    val path: String = layerPath(shape).trim()
    when (val optional: OptionalLayer = generator.optionalLayer(writing.component.name, path)) {
        OptionalLayer.Nullable -> nullableLayers += shape
        is OptionalLayer.Flag ->
            param(
                    shape,
                    type = "Boolean",
                    kind = ParamKind.OptionalLayer,
                    content = PenpotParameterContent.Shown(name),
                    doc =
                        if (isHidden) "if `$name` is drawn, hidden in the design by default."
                        else "if `$name` is drawn, as in the design by default.",
                    name = optional.parameter,
                    default = if (isHidden) "false" else "true",
                )
                ?.let { conditions[shape] = it }
        is OptionalLayer.Required ->
            // The copy that hides it reports it
            if (isHidden) {
                problem(
                    PenpotComponentRule.Layers,
                    "${shape.what()} is hidden in the main, so it is optional, which " +
                        "it can't be, as ${optional.reason}: show it, or delete it",
                )
            }
    }
}

/**
 * A layer marked as a slot, as `value()`: a `value: @Composable () -> Unit` parameter whose default
 * is what the layer generates without the mark, as a list board is marked with `[]`. The caller
 * decides its content and its size, so the fixed sizes of the layer don't fail and are not drawn;
 * where it is in its parent, its margin, its alignment and a fill, stays in the component. The
 * parameters of its default content stay parameters of the component, and the layer's own one takes
 * its kind after the name, as `valueText: String` for a text: the hand-written component that
 * passes its own content passes them too. A copy of a UI component is a slot already: the mark only
 * lets its size be the caller's.
 */
internal fun PenpotVariantWriter.markedSlot(
    shape: PenpotShape,
    parent: Parent,
    parentShape: PenpotShape?,
): Call? {
    slotLayers += shape
    if (shape.component != null && shape.componentKind == PenpotComponentKind.Component) {
        return copy(shape, parent, parentShape)
    }
    val content: Call = layer(shape, Parent.Slot, parentShape) ?: return null
    val name: String = slotName(shape)
    val slot: String =
        param(
            shape,
            type = "@Composable () -> Unit",
            kind = ParamKind.OptionalSlot,
            content = PenpotParameterContent.DesignedSlot(name),
            doc = "the content of `$name`, the design's by default.",
            name = name,
        ) ?: return null
    slotDefaults[slot] = content
    return slotBox(Call(slot), placement(shape, parent, parentShape, slot = true))
}

/**
 * The [content] of a slot, a copy, an item of a list or a layer marked as a slot, where its
 * [modifiers] place it. If they size it, the content has that size, as the layer in Penpot: the
 * `Box` gives it as the minimum one too.
 */
internal fun PenpotVariantWriter.slotBox(content: Call, modifiers: List<Call>): Call {
    if (modifiers.isEmpty()) return content
    writing.imports += PenpotComponentImports.Box
    val isSized: Boolean = modifiers.any {
        it.function !in PositionFunctions &&
            it.function != PenpotClickEffects.space(generator.themePrefix)
    }
    return Call(
        function = "Box",
        arguments = listOfNotNull(Arg("propagateMinConstraints", "true").takeIf { isSized }),
        modifiers = modifiers,
        children = listOf(content),
    )
}

/** The name of a layer marked as a slot, without the mark, as `value` for `value()`. */
internal fun PenpotVariantWriter.slotName(shape: PenpotShape): String =
    shape.name.trim().removeSuffix(SlotMark).trim()

/**
 * The name of the parameter of [shape] itself: its name, with the one of its board if other layers
 * have it too: see [repeatedNames]. A layer marked as a slot, whose name is the slot's, one with
 * the name of a variant property, or of a layer of another [kind] in other variants, also has its
 * kind, as `value text`.
 */
internal fun PenpotVariantWriter.ownName(shape: PenpotShape, kind: String): String {
    if (shape in slotLayers) return "${slotName(shape)} $kind"
    val name: String = layerPath(shape).replace(PathSeparator, " ")
    val kinds: Set<String> = writing.layerKinds[shape.name.trim()].orEmpty()
    val isProperty: Boolean =
        writing.propertyNames.any {
            it.toCamelName() == name.toCamelName()
        }
    val isOther: Boolean = kinds.size > 1 && kind != LayerKinds.first { it in kinds }
    return if (isProperty || isOther) "$name $kind" else name
}

/**
 * The name of [shape], as `title`, or with the one of its board, as `header › title`, if other
 * layers have it too: see [repeatedNames].
 */
internal fun PenpotVariantWriter.layerPath(shape: PenpotShape): String {
    val name: String = shape.name
    if (name.trim() !in writing.repeatedNames) return name
    fun board(of: PenpotShape): PenpotShape? =
        if (of.children.any { it === shape }) of else of.children.firstNotNullOfOrNull(::board)
    val board: PenpotShape = board(variant.root) ?: return name
    return if (board === variant.root) name else "${board.name.trim()}$PathSeparator${name.trim()}"
}

internal fun PenpotVariantWriter.vectorFix(): String =
    "make it a copy of a component of the group `${generator.config.iconsGroup}`, or " +
        "`${generator.config.imagesGroup}` if it has its own colors"

internal fun PenpotVariantWriter.layer(
    shape: PenpotShape,
    parent: Parent,
    parentShape: PenpotShape?,
): Call? {
    if (shape !== variant.root && shape.component != null) {
        return copy(shape, parent, parentShape)
    }
    if (drawsIcon(shape)) {
        problem(
            PenpotComponentRule.Layers,
            "${shape.what()} draws an icon: " +
                if (shape === variant.root) {
                    "move the component to the group `${generator.config.iconsGroup}`, or to " +
                        "`${generator.config.imagesGroup}` if it has its own colors"
                } else vectorFix(),
        )
        return null
    }
    return when (shape.type) {
        "frame",
        "rect",
        "circle" -> board(shape, parent, parentShape)
        "text" -> text(shape, parent, parentShape)
        "image" -> photo(shape, parent, parentShape)
        "path",
        "svg-raw",
        "bool" -> {
            problem(
                PenpotComponentRule.Layers,
                "${shape.what()} is a vector: ${vectorFix()}",
            )
            null
        }
        "group" -> {
            problem(
                PenpotComponentRule.Layout,
                "${shape.what()} is a group: use a board with a flex layout",
            )
            null
        }
        else -> {
            problem(
                PenpotComponentRule.Unsupported,
                "`${shape.name}` is a `${shape.type}` layer: use a board, a text, an " +
                    "image or a copy of a component",
            )
            null
        }
    }
}

/**
 * A layer named as an icon, a logo or a mark, as `google mark`, that is only vectors: an icon drawn
 * in place.
 */
internal fun PenpotVariantWriter.drawsIcon(shape: PenpotShape): Boolean {
    fun parts(layer: PenpotShape): List<PenpotShape> =
        listOf(layer) + layer.children.flatMap(::parts)
    val words: List<String> = shape.name.lowercase().split(NonLetters)
    if (words.none { it in IconNames }) return false
    val parts: List<PenpotShape> = parts(shape)
    return parts.any { it.type in Vectors } &&
        parts.all { it.type in Vectors || it.type in DrawingContainers }
}

internal fun PenpotVariantWriter.overflows(shape: PenpotShape, board: PenpotShape): Boolean =
    shape.width > board.width + SizeTolerance || shape.height > board.height + SizeTolerance

/**
 * The pictures of [board] that overflow it, which it clips, without the proportion lock: a
 * [PenpotComponentRule.Sizes] problem each, as only the lock crops them. The layers of a flex
 * layout are sized by it, so only the ones placed by their position count.
 */
internal fun PenpotVariantWriter.unlockedCrops(board: PenpotShape): List<PenpotShape> =
    if (!board.clipsContent) emptyList()
    else
        board.children.filter { child ->
            (!board.hasFlow || child.isAbsolute) &&
                !child.proportionLock &&
                generator.isPicture(child) &&
                overflows(child, board)
        }

/**
 * A board that crops a picture, drawn with `ContentScale.Crop`: a `Painter` for a photo or a copy
 * of an image component, and an `ImageVector` for a copy of an icon one. The kind of the component
 * says which, not its size.
 */
internal fun PenpotVariantWriter.croppedPhoto(
    shape: PenpotShape,
    photo: PenpotShape,
    parent: Parent,
    parentShape: PenpotShape?,
): Call? {
    val modifiers: MutableList<Call> = mutableListOf()
    modifiers += placement(shape, parent, parentShape)
    val shapeExpression: String? = shapeOf(shape)
    if (shape in nullableLayers) nullableLayers += photo
    modifiers += click(shape, shapeExpression)
    // The photo covers the board, its corners too
    modifiers += decoration(shape, shapeExpression, shapeExpression, isCovered = true)
    pictureHover(photo)?.let { modifiers += it }
    if (photo.component != null && photo.componentKind == PenpotComponentKind.Icon) {
        return icon(
            photo,
            crop = true,
            modifiers,
            what = ", cropped to `${shape.name}`",
        )
    }
    val painter: String = painterParam(photo, ::pictureDoc) ?: return null
    writing.imports +=
        listOf(
            PenpotComponentImports.Image,
            PenpotComponentImports.Painter,
            PenpotComponentImports.ContentScale,
        )
    return Call(
        function = "Image",
        arguments =
            listOf(
                Arg("painter", painter),
                Arg("contentDescription", "null"),
                Arg("contentScale", "ContentScale.Crop"),
            ),
        modifiers = modifiers,
    )
}
