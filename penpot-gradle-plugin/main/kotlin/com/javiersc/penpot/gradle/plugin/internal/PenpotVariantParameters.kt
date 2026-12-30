package com.javiersc.penpot.gradle.plugin.internal

internal fun PenpotVariantWriter.problem(rule: PenpotComponentRule, message: String) {
    problems += Problem(rule, message, layerNames.toList())
}

/** A parameter named after [shape], or null if its name can't be one. */
internal fun PenpotVariantWriter.param(
    shape: PenpotShape,
    type: String,
    kind: ParamKind,
    content: PenpotParameterContent,
    doc: String,
    name: String = shape.name,
    list: String? = null,
    checkLayerName: Boolean = true,
    default: String? = null,
): String? {
    // A copy that keeps the name that Penpot gives it, as `Buttons / close`, is `close`
    val parameter: String =
        if (name == shape.name) name.substringAfterLast(" / ").toCamelName() else name.toCamelName()
    when {
        // The name of a root is the one of its component
        checkLayerName && shape === variant.root -> {
            problem(
                PenpotComponentRule.Names,
                "the root board is a photo, so its parameter has no name: put the " +
                    "photo in a layer inside it, named as its parameter, as `photo`",
            )
            return null
        }
        parameter.isEmpty() || parameter.first().isDigit() -> {
            problem(
                PenpotComponentRule.Names,
                "${shape.what()} is not a valid parameter name: rename it, starting with a " +
                    "letter",
            )
            return null
        }
    }
    val previous: String? = paramLayers.put(parameter, shape.name)
    if (previous != null) {
        if (shape in repeatedCopies) return null
        problem(
            PenpotComponentRule.Names,
            "the layers `$previous` and `${shape.name}` are the same parameter " +
                "`$parameter`: rename one",
        )
        return null
    }
    if (shape in nullableLayers && (kind == ParamKind.Value || kind == ParamKind.Slot)) {
        conditions[shape] = "$parameter != null"
        params +=
            Param(
                name = parameter,
                type = if (kind == ParamKind.Slot) "($type)?" else "$type?",
                kind = ParamKind.OptionalLayer,
                content = content,
                doc = "${doc.removeSuffix(".")}, or null without it.",
                default = "null",
            )
        return parameter
    }
    params +=
        Param(
            name = parameter,
            type = type,
            kind = kind,
            content = content,
            doc = doc,
            list = list,
            default = default,
        )
    return parameter
}

/** A parameter of Compose that a click or a text field also takes, as `enabled`. */
internal fun PenpotVariantWriter.behavior(
    shape: PenpotShape,
    name: String,
    type: String,
    default: String,
    content: PenpotParameterContent,
    doc: String,
): String? =
    param(
        shape,
        type = type,
        kind = ParamKind.Behavior,
        content = content,
        doc = doc,
        name = name,
        checkLayerName = false,
        default = default,
    )

/**
 * The `Painter` parameter of the picture [shape], or the one of the picture that it is a blurred
 * copy of: see [blurredCopies].
 */
internal fun PenpotVariantWriter.painterParam(
    shape: PenpotShape,
    doc: (PenpotShape) -> String,
): String? {
    val picture: PenpotShape = blurredCopies[shape] ?: shape
    // The blurred copy is under its picture, so it comes first
    if (picture !== shape && isOptionalPicture(picture)) nullableLayers += picture
    val painter: String =
        pictureParams[picture]
            ?: param(
                picture,
                type = "Painter",
                kind = ParamKind.Value,
                content = PenpotParameterContent.Image(picture.name),
                doc = doc(picture),
                name = ownName(picture, "image"),
            )
            ?: return null
    if (picture in blurredCopies.values || picture in glowPictures) {
        pictureParams[picture] = painter
    }
    conditions[picture]?.let { conditions[shape] = it }
    return painter
}

/** What the parameter of the [picture] is. */
internal fun PenpotVariantWriter.pictureDoc(picture: PenpotShape): String {
    val board: PenpotShape? = boardOf(picture)?.takeIf { generator.croppingPhoto(it) === picture }
    if (board == null) return "the image of `${picture.name}`."
    val what: String = picture.component?.let { ", a copy of `$it`" }.orEmpty()
    return "the image of `${picture.name}`$what, cropped to `${board.name}`."
}

/** A copy of the component hides [picture], or the board that it covers. */
internal fun PenpotVariantWriter.isOptionalPicture(picture: PenpotShape): Boolean {
    val board: PenpotShape? = boardOf(picture)?.takeIf { generator.croppingPhoto(it) === picture }
    return listOfNotNull(picture, board).any {
        val name: String = it.name.trim()
        (it.isHidden || name in generator.hiddenLayers[writing.component.name].orEmpty()) &&
            generator.optionalLayer(writing.component.name, name) == OptionalLayer.Nullable
    }
}
