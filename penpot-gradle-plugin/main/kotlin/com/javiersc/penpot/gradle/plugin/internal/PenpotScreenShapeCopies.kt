package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * A copy of a component: which one it is, and its layers by the name that they have in the
 * component, with their texts and if they are hidden. A layer whose main isn't in the library, as
 * in a copy that didn't take the last changes of the library, keeps its own name and says it with
 * `unresolved`.
 *
 * The names of the layers of a main are its own ones, but not the ones inside a copy that it has,
 * [isInCopy], which are of the component of that copy: an icon swapped there is still its `icon`,
 * and not the `Icons / icon` that Penpot names it.
 */
internal fun PenpotScreenShapeExtractor.copy(
    objects: JsonObject,
    shape: JsonObject,
    isRoot: Boolean,
    isInCopy: Boolean = false,
): JsonObject? {
    val ownLinks = PenpotLinkMarks(shape.string("name").orEmpty())
    val ownName: String = ownLinks.name
    if (ownName.startsWith("hotspot", ignoreCase = true)) return null
    val out: MutableMap<String, JsonElement> = mutableMapOf()
    val main: JsonObject? = shape.string("shapeRef")?.let(libraryObjects::get)
    // A copy swapped for another component, as an icon for another one, keeps its place,
    // its slot, in the main: its `shapeRef` is the main of the new component
    val ownSlot: JsonObject? = swapSlot(shape)
    val slot: JsonObject? = ownSlot ?: main?.let(::inheritedSlot)
    val mainLinks: PenpotLinkMarks? =
        if (isRoot || !resolvesNames && !isInCopy) null
        else (slot ?: main)?.string("name")?.let(::PenpotLinkMarks)
    val written: String = mainLinks?.name ?: ownName
    // A copy says what only it is with marks in its name, which aren't its name: a copy of
    // a screen in its own name, a copy inside a component in the one of its main
    val copyMarks: PenpotCopyMarks? =
        if (shape.string("componentId") != null) PenpotCopyMarks(written) else null
    // A layer inside a main that isn't a copy has its marks in its name too, as `minus
    // @clickable` or `title @lines: 2`, which its component does: the screen reads its
    // name without them
    val layerName: String? =
        when {
            copyMarks != null -> null
            shape.string("type") == "text" -> PenpotTextMarks(written).name
            else -> PenpotCopyMarks(written).name
        }
    val name: String = copyMarks?.name ?: layerName ?: written
    out["name"] = JsonPrimitive(name)
    val marks: List<String> = copyMarks?.let { marksOfCopy(shape, it.marks, ownName) }.orEmpty()
    if (marks.isNotEmpty()) out["marks"] = JsonArray(marks.map(::JsonPrimitive))
    if (shape.string("type") == "text") stringMarks(shape, written, out)
    if (!isRoot && written != ownName) out["layerName"] = JsonPrimitive(ownName)
    if (resolvesNames && !isRoot && main == null) out["unresolved"] = JsonPrimitive(true)
    // A copy swapped for another component, or for another variant of it, has the style of
    // the new one and the size of its slot. One swapped in the main that it copies has the
    // size that it has there
    val styled: JsonObject? = main ?: slot
    if (resolvesNames && styled != null) {
        // A copy of a screen has the size of its place, and draws its own effects in it
        val changed: List<String> =
            PenpotComponents.changedStyles(shape, styled, ownSlot ?: styled).filterNot {
                isRoot && it in PenpotScreensExtractor.PlaceGroups ||
                    it != PenpotComponents.SizeGroup && slot != null && isOfSlot(it, shape, slot)
            }
        val touched: List<String> = shape.strings("touched")
        // Penpot marks a layer swapped for another component as swapped, and not its size,
        // which is the one of the new component
        val isSwapped: Boolean = touched.any { it.startsWith(PenpotScreensExtractor.SwapSlot) }
        val (own: List<String>, outdated: List<String>) =
            changed.partition { group ->
                isSwapped && group == PenpotComponents.SizeGroup ||
                    touched.any { it in touchedGroups(group) }
            }
        if (own.isNotEmpty())
            out[PenpotScreensExtractor.ChangedKey] = JsonArray(own.map(::JsonPrimitive))
        if (PenpotComponents.TextStyleGroup in own) {
            fun JsonObject.typography(): String? = child("appliedTokens")?.string("typography")
            fun JsonObject.align(): String =
                (this["content"] as? JsonObject)?.let(::textAlign) ?: "left"
            // The style that a copy gives to a text has its alignment too
            val isRealigned: Boolean = shape.align() != styled.align()
            if (isRealigned || shape.align() != "left") {
                out["textAlign"] = JsonPrimitive(shape.align())
            }
            if (!isRealigned && shape.typography() == styled.typography()) {
                out[PenpotScreensExtractor.SameTypographyKey] = JsonPrimitive(true)
            }
        }
        if (PenpotComponents.SizeGroup in own) {
            out[PenpotScreensExtractor.MainSizeKey] =
                PenpotComponents.mainSize(shape, ownSlot ?: styled)
        }
        if (outdated.isNotEmpty()) out[PenpotScreensExtractor.OutdatedKey] = JsonPrimitive(true)
    }
    out["type"] = JsonPrimitive(shape.string("type").orEmpty())
    if (shape.flag("hidden") == true) out["hidden"] = JsonPrimitive(true)
    // The layers inside a copy too, as the items of a list that the screen draws
    layout(shape, out)
    if (isRoot) shadows(objects, shape, out)
    else if (PenpotPictureGlow.isMarked(shape.string("name"))) {
        if (
            JsonObject(out).strings(PenpotScreensExtractor.ChangedKey).any {
                it == PenpotLayerStyle.Glow.group
            }
        ) {
            out[PenpotPictureGlow.ShadowsKey] = PenpotPictureGlow.dropShadows(shape)
        }
        // The app takes it from the picture, and only the comparisons with Penpot need it
        PenpotPictureGlow.dropShadows(shape).firstOrNull()?.let { shadow ->
            (shadow as? JsonObject)?.get("color")?.let {
                out[PenpotPictureGlow.DesignColorKey] = it
            }
        }
    }
    // The effects of a layer inside a copy are drawn by its component
    if (isRoot && resolvesNames && main != null) out += PenpotLayerEffects.of(shape, main)
    // The size of a text or a drawing inside a copy follows from its component, and it
    // changes with each text, so it is only kept if the copy changes it
    if (
        !isRoot &&
            PenpotScreensExtractor.MainSizeKey !in out &&
            shape.string("type") in PenpotScreensExtractor.SizedByComponent
    ) {
        out -= setOf("width", "height")
    }
    // A layer has the links of its main, until the copy gives it another name
    val links: List<String> =
        ownLinks.marks
            .ifEmpty {
                mainLinks?.marks.orEmpty().takeIf {
                    PenpotScreensExtractor.NameGroup !in shape.strings("touched")
                }
            }
            .orEmpty()
    interactions(shape, links, out)
    shape.string("componentId")?.let { id -> component(id)?.let { out["copy"] = it } }
    (shape["content"] as? JsonObject)?.let { content ->
        out["text"] = JsonPrimitive(PenpotScreensExtractor.text(content))
        PenpotStrongWords.of(content)
            .ifEmpty { null }
            ?.let { words ->
                out[PenpotStrongWords.Key] = JsonArray(words.map(::JsonPrimitive))
            }
        // With a style of its own, as the one of an item of a list, it keeps its alignment
        if ("textAlign" !in out) {
            textAlign(content)?.let { out["textAlign"] = JsonPrimitive(it) }
        }
    }
    // Its component draws the lines that its copies need: see [PenpotWrappedText]
    lines(shape, out)
    // The photo of a copy in a screen, as the logo of a company, is a sample of its data
    image(shape)?.let { out["image"] = it }
    val layers: List<JsonObject> =
        shape.strings("shapes").reversed().mapNotNull { id ->
            (objects[id] as? JsonObject)?.let {
                copy(
                    objects,
                    it,
                    isRoot = false,
                    isInCopy = isInCopy || !isRoot && shape.string("componentId") != null,
                )
            }
        }
    val children: List<JsonObject> =
        if (shape.flag("hidden") == true) layers.map(::withoutLinks) else layers
    if (children.isNotEmpty()) out["children"] = JsonArray(children)
    return JsonObject(out)
}

/** A [layer] of a hidden one, whose clicks nobody makes. */
internal fun PenpotScreenShapeExtractor.withoutLinks(layer: JsonObject): JsonObject {
    val children: List<JsonObject> = layer.objects("children").map(::withoutLinks)
    return JsonObject(
        layer.mapKeys { (key, _) ->
            if (key == "interactions") PenpotScreenNotes.HiddenLinksKey else key
        } + if (children.isEmpty()) emptyMap() else mapOf("children" to JsonArray(children))
    )
}

/**
 * The marks of a copy: the ones of its [ownName] if somebody renames it, and the ones [ofMain],
 * unless its own say the same, as the lines of the same text.
 */
private fun marksOfCopy(shape: JsonObject, ofMain: List<String>, ownName: String): List<String> {
    if (PenpotScreensExtractor.NameGroup !in shape.strings("touched")) return ofMain
    val own: List<String> = PenpotCopyMarks(ownName).marks
    fun what(mark: String): String =
        if (LayerOfMark in mark) mark.substringBefore(LayerOfMark) else mark.substringBefore(":")
    val said: Set<String> = own.map(::what).toSet()
    return own + ofMain.filterNot { what(it) in said }
}

/** What is between the layer and its value in a mark that names one, as `@lines: title = 2`. */
private const val LayerOfMark: String = " = "

/**
 * What a text of a copy says that it is, data or a string, with marks in its name, as
 * `title @data`: the ones of the name that the copy gives it, in `marks`, and the ones of its name
 * in its main, [written], in `mainMarks`.
 */
internal fun PenpotScreenShapeExtractor.stringMarks(
    shape: JsonObject,
    written: String,
    out: MutableMap<String, JsonElement>,
) {
    val isRenamed: Boolean =
        resolvesNames && PenpotScreensExtractor.NameGroup in shape.strings("touched")
    val own: List<String> =
        if (isRenamed)
            PenpotTextMarks(PenpotLinkMarks(shape.string("name").orEmpty()).name).stringMarks
        else emptyList()
    val main: List<String> = PenpotTextMarks(written).stringMarks
    if (own.isNotEmpty()) out["marks"] = JsonArray(own.map(::JsonPrimitive))
    if (main.isNotEmpty()) {
        out[PenpotStringRules.MainMarksKey] = JsonArray(main.map(::JsonPrimitive))
    }
}

/** What Penpot marks as touched in a layer of a copy whose style [group] is changed. */
internal fun PenpotScreenShapeExtractor.touchedGroups(group: String): Set<String> =
    when (group) {
        PenpotComponents.SizeGroup -> setOf("geometry-group", "layout-item")
        PenpotComponents.TextStyleGroup -> setOf(group, "text-content-attribute", "content-group")
        else -> setOf(group)
    }

/**
 * If the style [group] of the swapped copy [shape] is one that the main around it gives to its
 * [slot], as the corners of a photo, whichever the copy in it is.
 */
internal fun PenpotScreenShapeExtractor.isOfSlot(
    group: String,
    shape: JsonObject,
    slot: JsonObject,
): Boolean =
    slot.strings("touched").any { it in touchedGroups(group) } &&
        group !in PenpotComponents.changedStyles(shape, slot)

/** The layer of the main that a copy swapped for another component, as an icon, takes. */
internal fun PenpotScreenShapeExtractor.swapSlot(shape: JsonObject): JsonObject? =
    shape
        .strings("touched")
        .firstOrNull { it.startsWith(PenpotScreensExtractor.SwapSlot) }
        ?.removePrefix(PenpotScreensExtractor.SwapSlot)
        ?.let(libraryObjects::get)

/**
 * The slot of a layer swapped in a copy that is inside another component, as the icon of a
 * `nav-row` swapped in the main of an `account-nav`: a copy of that `account-nav` refers to the
 * swapped layer, whose name is the one of the new component, as `Icons / icon`, so its name in
 * `nav-row`, as `icon`, is the one of the slot. Along the layers that [main] copies, until one that
 * is renamed, whose name is its own.
 */
internal fun PenpotScreenShapeExtractor.inheritedSlot(main: JsonObject): JsonObject? {
    var layer: JsonObject = main
    repeat(PenpotScreensExtractor.MaxNesting) {
        swapSlot(layer)?.let {
            return it
        }
        if (PenpotScreensExtractor.NameGroup in layer.strings("touched")) return null
        layer = layer.string("shapeRef")?.let(libraryObjects::get) ?: return null
    }
    return null
}

/** The component, its variant, its marks and the size of its main. */
internal fun PenpotScreenShapeExtractor.component(id: String): JsonObject? {
    val component: JsonObject = components[id] ?: return null
    val fullName: String = PenpotScreensExtractor.fullName(component)
    val group: String = drawings.of(component.string("path").orEmpty())
    val properties: Map<String, JsonElement> =
        component.objects("variantProperties").associate {
            it.string("name").orEmpty() to JsonPrimitive(it.string("value").orEmpty())
        }
    val main: JsonObject? = component.string("mainInstanceId")?.let(libraryObjects::get)
    return JsonObject(
        buildMap {
            put("component", JsonPrimitive(fullName))
            put("group", JsonPrimitive(group))
            if (properties.isNotEmpty()) put("properties", JsonObject(properties))
            component.string("annotation")?.trim()?.takeIf(String::isNotEmpty)?.let {
                put("annotation", JsonPrimitive(it))
            }
            main?.get("width")?.let { put("mainWidth", it) }
            main?.get("height")?.let { put("mainHeight", it) }
        }
    )
}

/** The size, the layout and the paints of a layer, which the screen draws. */
internal fun PenpotScreenShapeExtractor.layout(
    shape: JsonObject,
    out: MutableMap<String, JsonElement>,
) {
    listOf("width", "height").forEach { key ->
        shape[key]?.takeUnless { it.isNothing() }?.let { out[key] = it }
    }
    PenpotScreensExtractor.ScreenKeys.forEach { key ->
        shape[key]?.takeUnless { it.isNothing() }?.let { out[key] = it }
    }
    if (shape.flag("layoutItemAbsolute") == true) out["absolute"] = JsonPrimitive(true)
    if (shape.flag("fixedScroll") == true) out["fixedScroll"] = JsonPrimitive(true)
    if (shape.flag(ProportionLockKey) == true) out[ProportionLockKey] = JsonPrimitive(true)
    // Kept only when it is on, as most boards clip their layers
    if (shape.flag("showContent") == true) out["showContent"] = JsonPrimitive(true)
    val fills: List<JsonObject> = shape.objects("fills")
    if (fills.isNotEmpty()) out["fills"] = JsonPrimitive(fills.size)
    if (shape.child("appliedTokens")?.string("fill") == null) {
        fills.singleOrNull()?.string("fillColor")?.let {
            out[PenpotLayerStyles.FillColorKey] = JsonPrimitive(it)
        }
    }
    val strokes: List<JsonObject> = shape.objects("strokes")
    if (strokes.isNotEmpty()) out["strokes"] = JsonPrimitive(strokes.size)
    strokes.singleOrNull()?.let(PenpotSideBorder::of)?.let {
        out[PenpotLayerStyles.StrokeSidesKey] = it
    }
    strokes.singleOrNull()?.let(::strokeKind)?.let {
        out[PenpotLayerStyles.StrokeKindKey] = JsonPrimitive(it)
    }
    val shadows: List<JsonObject> = shape.objects("shadow").filter { it.flag("hidden") != true }
    if (shadows.isNotEmpty()) out["shadows"] = JsonPrimitive(shadows.size)
}

/**
 * The shadows of a [shape] that the screen draws: the ones of a picture marked with `@glow`, whose
 * color is the one of the picture, or the ones that aren't cut by its board.
 */
internal fun PenpotScreenShapeExtractor.shadows(
    objects: JsonObject,
    shape: JsonObject,
    out: MutableMap<String, JsonElement>,
) {
    val hasToken: Boolean = shape.child("appliedTokens")?.string("shadow") != null
    if (PenpotPictureGlow.isMarked(shape.string("name"))) {
        out[PenpotPictureGlow.ShadowsKey] = PenpotPictureGlow.dropShadows(shape)
    } else if (!hasToken && !PenpotPictureGlow.isShadowSeen(shape, objects)) {
        out.remove("shadows")
    }
}

/** How a [stroke] is drawn, as `outer dashed`, null for a solid one inside its layer. */
internal fun PenpotScreenShapeExtractor.strokeKind(stroke: JsonObject): String? =
    listOfNotNull(
            stroke.string("strokeAlignment").takeUnless { it == "inner" },
            stroke.string("strokeStyle").takeUnless { it == "solid" },
        )
        .joinToString(" ")
        .takeIf(String::isNotEmpty)

/** The photo of the fills of a shape: its media id, name and type. */
internal fun PenpotScreenShapeExtractor.image(shape: JsonObject): JsonObject? {
    val image: JsonObject =
        shape.objects("fills").firstNotNullOfOrNull { it.child("fillImage") } ?: return null
    val id: String = image.string("id") ?: return null
    return JsonObject(
        mapOf(
            "id" to JsonPrimitive(id),
            "name" to JsonPrimitive(image.string("name").orEmpty()),
            "mtype" to JsonPrimitive(image.string("mtype").orEmpty()),
        )
    )
}

/** The lines of a text, kept only when it has several ones. */
internal fun PenpotScreenShapeExtractor.lines(
    shape: JsonObject,
    out: MutableMap<String, JsonElement>,
) {
    PenpotTextLines.of(shape)?.let { out[PenpotTextLines.Key] = JsonPrimitive(it) }
}

/**
 * The alignment of the paragraphs of a Penpot text, as `center`, when it isn't the one of the
 * start, `left`; the one of its first paragraph, as a text has one style.
 */
internal fun PenpotScreenShapeExtractor.textAlign(content: JsonObject): String? {
    fun firstParagraph(node: JsonObject): JsonObject? =
        if (node.string("type") == "paragraph") node
        else node.objects("children").firstNotNullOfOrNull(::firstParagraph)
    return firstParagraph(content)?.string("textAlign")?.takeUnless { it == "left" }
}
