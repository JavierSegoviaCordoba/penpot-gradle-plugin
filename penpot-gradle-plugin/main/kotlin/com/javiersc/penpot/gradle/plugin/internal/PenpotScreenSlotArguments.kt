package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/** The copy that goes in a slot, which draws what each variant of a toggle has. */
internal fun PenpotScreenWriter.slotArgument(
    node: JsonObject,
    copy: JsonObject,
    api: PenpotComponentApi,
    parameter: PenpotComponentParameter,
    content: PenpotParameterContent.Slot,
    path: List<String>,
    indent: Int,
    layer: JsonObject?,
    where: String,
): String? {
    val slot: JsonObject? = layer?.takeIf { it.child("copy") != null }
    return when {
        slot == null && parameter.hasDefault -> null
        // The variant of the copy doesn't draw it, so it draws nothing
        slot == null && !variantHas(api, copy, content.layer) -> content.emptyLambda
        slot == null -> {
            problem(
                PenpotScreenRule.Copies,
                "$where has no copy `${content.layer}`",
            )
            null
        }
        slot.flag("hidden") == true && parameter.isNullable -> "null"
        else -> {
            val lambda: List<String> = content.takes
            // The colors that only other variants give stay as the slot has them
            val given: List<String> =
                lambda - unspecified(api, copy, parameter.name) - ownClickOf(slot, node, api)
            val head: String =
                if (lambda.isEmpty()) "{"
                else
                    lambda.joinToString(prefix = "{ ", postfix = " ->") {
                        if (it in given) it else "_"
                    }
            val pad: String = "    ".repeat(indent)
            val toggled: ScreenToggled? = toggled(copy, api, path)
            val other: JsonObject? = toggled?.otherSlot(slot, copy, content.layer)
            if (toggled == null || other == null) {
                val inner: String =
                    call(slot, path + content.layer, slotSize(slot), given, indent + 1)
                "$head\n$pad    $inner\n$pad}"
            } else {
                // Its content changes with it, as the box of a checkbox
                fun drawn(copy: JsonObject): String =
                    call(copy, path + content.layer, slotSize(copy), given, indent + 2)
                val drawn: String = drawn(slot)
                val changed: String = drawn(other)
                val on: String = if (toggled.isDrawnOn) drawn else changed
                val off: String = if (toggled.isDrawnOn) changed else drawn
                "$head\n$pad    if (${toggled.isOn}) {\n$pad        $on\n" +
                    "$pad    } else {\n$pad        $off\n$pad    }\n$pad}"
            }
        }
    }
}

/**
 * The modifier of a [copy] in a slot that hugs its layers, of a component with a layer that fills
 * it, as a checkbox with its text: without it, it would take all the width that the slot gives.
 */
private fun PenpotScreenWriter.slotSize(copy: JsonObject): String? {
    val hugs: Boolean = copy.string("layoutItemHSizing") == "auto" && hugsFillingLayers(copy)
    return if (hugs) "Modifier.${ownWidth()}" else null
}

/** An icon of the copy, or the one of its main. */
internal fun PenpotScreenWriter.iconArgument(
    api: PenpotComponentApi,
    parameter: PenpotComponentParameter,
    layer: JsonObject?,
    where: String,
): String? {
    val icon: JsonObject? =
        layer?.takeIf { it.child("copy") != null } ?: mainLayer(api, parameter.layer!!)
    return when {
        layer?.flag("hidden") == true && parameter.isNullable ->
            if (parameter.hasDefault) null else "null"
        layer == null && parameter.hasDefault -> null
        icon == null -> {
            problem(
                PenpotScreenRule.Copies,
                "$where has no icon `${parameter.layer}`",
            )
            null
        }
        else -> drawing(icon, where)
    }
}

/** An image of the theme, or a photo, which is data of the screen. */
internal fun PenpotScreenWriter.imageArgument(
    api: PenpotComponentApi,
    parameter: PenpotComponentParameter,
    path: List<String>,
    layer: JsonObject?,
    where: String,
): String? {
    val image: JsonObject? =
        layer?.let(::firstCopy) ?: mainLayer(api, parameter.layer!!)?.let(::firstCopy)
    val photo: JsonObject? = layer?.let(::firstImage)
    return when {
        layer?.flag("hidden") == true && parameter.isNullable ->
            if (parameter.hasDefault) null else "null"
        layer == null && parameter.hasDefault -> null
        // A photo of the screen, as the logo of a company: data of the screen, with
        // the one of the design as sample
        photo != null && layer?.let(::firstCopy) == null ->
            placeholder(
                ScreenLeaf(
                    path,
                    parameter.name,
                    parameter.type,
                    sampleImage(photo),
                    parameter.imports,
                )
            )
        image == null -> {
            // The design doesn't give it, so it is a parameter of the screen
            // without sample
            lacks += "$label: $where: the image `${parameter.layer}` of `${api.penpotName}`"
            placeholder(ScreenLeaf(path, parameter.name, parameter.type, null, parameter.imports))
        }
        else -> drawing(image, where)
    }
}

/** The cell of a code. */
internal fun PenpotScreenWriter.cellArgument(
    node: JsonObject,
    parameter: PenpotComponentParameter,
    content: PenpotParameterContent.Cell,
    path: List<String>,
    indent: Int,
    where: String,
): String? {
    val cell: JsonObject? = cells(node, content.component).firstOrNull()
    return if (cell == null) {
        problem(
            PenpotScreenRule.Copies,
            "$where has no copy of `${content.component}`",
        )
        null
    } else {
        val lambda: List<String> = content.takes
        val pad: String = "    ".repeat(indent)
        val inner: String = call(cell, path + parameter.name, null, lambda, indent + 1)
        "{ ${lambda.joinToString()} ->\n$pad    $inner\n$pad}"
    }
}
