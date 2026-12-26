package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The state of a [copy] of a checkbox or a switch, which the caller of the screen changes with its
 * callback, with the one of the design as sample. The items of a list are of their caller, and a
 * variant that isn't clicked or without the other one doesn't change.
 */
internal fun PenpotScreenWriter.toggled(
    copy: JsonObject,
    api: PenpotComponentApi,
    path: List<String>,
): ScreenToggled? {
    val toggle: PenpotComponentToggle = api.toggle ?: return null
    if (literal > 0 || isUnclicked(api, copy)) return null
    val properties: JsonObject = copy.child("properties").orEmptyObject()
    val drawn: String? = properties.string(toggle.property)
    val isDrawnOn: Boolean = drawn == toggle.on
    if (!isDrawnOn && drawn != toggle.off) return null
    val changed: String = if (isDrawnOn) toggle.off else toggle.on
    val other: JsonObject =
        generator.mains[api.penpotName].orEmpty().firstOrNull { main ->
            val values: JsonObject = main.child("copy")?.child("properties").orEmptyObject()
            values.string(toggle.property) == changed &&
                values - toggle.property == properties - toggle.property
        } ?: return null
    val leaf =
        ScreenLeaf(
            path,
            CheckedParameter,
            "Boolean",
            "$isDrawnOn",
            doc = "if `${path.joinToString(" › ")}` is on.",
        )
    return ScreenToggled(this, toggle, placeholder(leaf), isDrawnOn, other)
}

/** The [code] of an argument, or null if the default of its parameter is enough. */
internal class ScreenUndrawn(val code: String?)

/** If a board of the copy [node] around its [layer] is hidden, so it isn't drawn. */
internal fun PenpotScreenWriter.isInHiddenBoard(node: JsonObject, layer: JsonObject): Boolean {
    fun visit(board: JsonObject, isHidden: Boolean): Boolean? {
        for (child: JsonObject in board.objects("children")) {
            if (child === layer) return isHidden
            visit(child, isHidden || child.flag("hidden") == true)?.let {
                return it
            }
        }
        return null
    }
    return visit(node, isHidden = false) == true
}

/** If a copy, [node], hides its [layer], or a board around it, and its component shows it. */
internal fun PenpotScreenWriter.isHiddenByCopy(
    node: JsonObject,
    copy: JsonObject,
    layer: JsonObject,
): Boolean {
    fun isHidden(root: JsonObject, layer: JsonObject): Boolean =
        layer.flag("hidden") == true || isInHiddenBoard(root, layer)
    if (!isHidden(node, layer)) return false
    val variants: List<JsonObject> = generator.mains[copy.string("component")].orEmpty()
    val main: JsonObject =
        variants.firstOrNull {
            it.child("copy")?.child("properties") == copy.child("properties")
        } ?: return true
    val shown: JsonObject = findLayer(main, layer.string("name").orEmpty()) ?: return true
    return !isHidden(main, shown)
}

/**
 * What a copy gives to a [parameter] of a layer that it doesn't draw: nothing, so the screen has no
 * parameter for a text that nobody sees. Null if it has to be the one of the design.
 */
internal fun PenpotScreenWriter.undrawnArgument(
    parameter: PenpotComponentParameter
): ScreenUndrawn? =
    when (parameter.content) {
        PenpotComponentParameter.Content.Text,
        PenpotComponentParameter.Content.Placeholder,
        PenpotComponentParameter.Content.Slot,
        PenpotComponentParameter.Content.Icon,
        PenpotComponentParameter.Content.Image,
        PenpotComponentParameter.Content.Callback ->
            when {
                parameter.hasDefault -> ScreenUndrawn(null)
                parameter.isNullable -> ScreenUndrawn("null")
                parameter.type == "String" -> ScreenUndrawn("\"\"")
                parameter.content == PenpotComponentParameter.Content.Slot ->
                    ScreenUndrawn(parameter.emptyLambda)
                parameter.type == "() -> Unit" -> ScreenUndrawn("{}")
                else -> null
            }
        else -> null
    }

/**
 * The class of the value of a sealed variant property of a copy, as
 * `CalendarDayPurpose.Status(state = CalendarDayState.Variance)`, with the arguments of what it
 * holds, as the ones of the composable.
 */
internal fun PenpotScreenWriter.sealedArgument(
    node: JsonObject,
    copy: JsonObject,
    api: PenpotComponentApi,
    sealed: PenpotComponentSealed,
    value: String?,
    path: List<String>,
    indent: Int,
): String? {
    val sealedValue: PenpotComponentSealedValue? = value?.let { sealed.values[it] }
    if (sealedValue == null) {
        val where: String = "`${path.joinToString(" › ")}`"
        problem(
            PenpotScreenRule.Copies,
            "$where: `$value` isn't a value of `${sealed.type}` of `${api.penpotName}`",
        )
        return null
    }
    if (sealedValue.isObject) return sealedValue.type
    val inside: PenpotComponentApi =
        api.copy(
            parameters = sealedValue.parameters,
            variants = api.variants + sealedValue.variants,
        )
    val pad: String = "    ".repeat(indent)
    val arguments: List<String> =
        sealedValue.parameters.mapNotNull { parameter ->
            argument(node, copy, inside, parameter, path, indent + 1)?.let {
                drawnParameters += parameter to it
                "${parameter.argument} = $it"
            }
        }
    return "${sealedValue.type}(\n" + arguments.joinToString("") { "$pad    $it,\n" } + "$pad)"
}

/** The icon or image of the theme that a copy of an icon or an image is. */
internal fun PenpotScreenWriter.drawing(copyNode: JsonObject, where: String): String? {
    val copy: JsonObject = copyNode.child("copy") ?: return null
    val component: String = copy.string("component").orEmpty()
    val properties: JsonObject = copy.child("properties").orEmptyObject()
    return when (copy.string("group")) {
        IconsGroup -> {
            val name: String = properties.string(IconName) ?: component.screenShortName()
            "${generator.theme}.icon.${name.toDrawingName()}"
        }
        ImagesGroup -> {
            val values: List<String> =
                properties.entries.map { (property, value) ->
                    val text: String = (value as JsonPrimitive).content
                    val isName: Boolean = text.firstOrNull()?.isLetter() == true
                    (if (isName) text else "$property $text").toDrawingName()
                }
            (listOf("${generator.theme}.image", component.screenShortName().toDrawingName()) +
                    values)
                .joinToString(".")
        }
        else -> {
            problem(
                PenpotScreenRule.Copies,
                "$where: `$component` isn't an icon nor an image",
            )
            null
        }
    }
}

/** The copies of [component] in a copy, as the cells of a code. */
internal fun PenpotScreenWriter.cells(node: JsonObject, component: String): List<JsonObject> =
    node.objects("children").flatMap { child ->
        if (child.child("copy")?.string("component") == component) listOf(child)
        else if (child.child("copy") == null) cells(child, component) else emptyList()
    }

/**
 * The fraction of a progress track of a copy that its fill fills in the design, as `400f / 400f`,
 * from their sizes along the flow of the track, as the component measures it. Null for the default
 * of the component if the copy doesn't have them.
 */
internal fun PenpotScreenWriter.fraction(
    node: JsonObject,
    parameter: PenpotComponentParameter,
): String? {
    val track: JsonObject = parameter.layer?.let { findLayer(node, it) } ?: node
    val fillName: String = FillName.find(parameter.doc)?.groupValues?.get(1) ?: return null
    val fill: JsonObject = findLayer(track, fillName) ?: return null
    // As the component: along the flow of the track, or its width without a flow
    val hasFlow: Boolean = track.string("layout") == "flex"
    val horizontal: Boolean = !hasFlow || track.string("layoutFlexDir") == "row"
    val padding: JsonObject? = track.child("layoutPadding")?.takeIf { hasFlow }
    val (size: String, start: String, end: String) =
        if (horizontal) Triple("width", "p4", "p2") else Triple("height", "p1", "p3")
    val filled: Double = fill.double(size) ?: return null
    val available: Double =
        (track.double(size) ?: return null) -
            (padding?.double(start) ?: 0.0) -
            (padding?.double(end) ?: 0.0)
    if (available <= 0.0) return null
    return "${filled.format()}f / ${available.format()}f"
}

/** The first layer of [node], or itself, with the fill of a photo. */
internal fun PenpotScreenWriter.firstImage(node: JsonObject): JsonObject? =
    if (node.child("image") != null) node
    else node.objects("children").firstNotNullOfOrNull(::firstImage)

/** The first text that is seen of a layer, or of its layers. */
internal fun PenpotScreenWriter.text(node: JsonObject): String? =
    if (node.flag("hidden") == true) null
    else node.string("text") ?: node.objects("children").firstNotNullOfOrNull(::text)

/** The texts of a layer and of its layers, out of the hidden ones. */
internal fun PenpotScreenWriter.texts(node: JsonObject): List<String> =
    if (node.flag("hidden") == true) emptyList()
    else listOfNotNull(node.string("text")) + node.objects("children").flatMap(::texts)

/** The sample of a photo of the design, the image of the screens file with its id. */
internal fun PenpotScreenWriter.sampleImage(node: JsonObject): String? {
    val image: JsonObject = node.child("image") ?: return null
    val id: String = image.string("id").orEmpty()
    if (generator.images.child(id)?.string("data") == null) {
        lacks +=
            "$label: the photo `${image.string("name")}` of `${node.string("name")}` isn't in the design"
        return null
    }
    generator.usedImages += id
    return "PenpotScreenImages.${generator.imageName(id)}"
}

internal fun PenpotScreenWriter.firstCopy(node: JsonObject): JsonObject? =
    if (node.child("copy") != null) node
    else node.objects("children").firstNotNullOfOrNull(::firstCopy)

/**
 * If the main of the variant of a [copy] of the component of [api] has the layer [name], true if
 * the variant isn't known.
 */
internal fun PenpotScreenWriter.variantHas(
    api: PenpotComponentApi,
    copy: JsonObject,
    name: String,
): Boolean {
    val properties: JsonObject = copy.child("properties").orEmptyObject()
    val main: JsonObject =
        generator.mains[api.penpotName].orEmpty().firstOrNull {
            it.child("copy")?.child("properties").orEmpty() == properties
        } ?: return true
    return findLayer(main, name) != null
}

/** As [variantHas], but false too for a layer that the main of the variant hides. */
internal fun PenpotScreenWriter.variantDraws(
    api: PenpotComponentApi,
    copy: JsonObject,
    name: String,
): Boolean {
    val properties: JsonObject = copy.child("properties").orEmptyObject()
    val main: JsonObject =
        generator.mains[api.penpotName].orEmpty().firstOrNull {
            it.child("copy")?.child("properties").orEmpty() == properties
        } ?: return true
    return findLayer(main, name)?.let { it.flag("hidden") != true } ?: false
}

/** The colors that the variant of [copy] doesn't give its [slot], as others do. */
internal fun PenpotScreenWriter.unspecified(
    api: PenpotComponentApi,
    copy: JsonObject,
    slot: String,
): Set<String> {
    val properties: JsonObject = copy.child("properties").orEmptyObject()
    return api.unspecified.entries
        .firstOrNull { (variant) ->
            variant.keys == properties.keys &&
                variant.all { (name, value) -> properties.string(name) == value }
        }
        ?.value
        ?.get(slot)
        .orEmpty()
}

/** The layer [name] in a variant of the component of [api] that has it. */
internal fun PenpotScreenWriter.mainLayer(api: PenpotComponentApi, name: String): JsonObject? =
    generator.mains[api.penpotName].orEmpty().firstNotNullOfOrNull { findLayer(it, name) }

internal fun PenpotScreenWriter.main(api: PenpotComponentApi, name: String): JsonObject? =
    mainLayer(api, name)
