package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The layers inside the [copy] of a component that don't have the style of its main, by the name of
 * the layer in the component: their `color` if it is another one, a token or a value without one,
 * the other style groups that they override, as `touched`, and their `size` if it is fixed at
 * another one, or the `stroke` of an icon. If the color of a text or an icon is another one, all of
 * them are here, without `color` the ones that keep theirs. The copies inside of the copy and the
 * items of its lists are not read, as they are the caller's, except the layers that they hide,
 * `hidden`, as their component draws them. The `overrides` of a layer are the values of its corners
 * and its padding if it overrides them, as a component can take them as parameters, and the ones of
 * its corners if it has the corners of the root in its component and the copy gives the root
 * others, so the generator knows whether it follows the root.
 */
internal fun PenpotShapeExtractor.layerOverrides(
    objects: JsonObject,
    copy: JsonObject,
): List<JsonObject> {
    val layers: MutableList<JsonObject> = mutableListOf()
    val mainRoot: JsonObject? = copy.string("shapeRef")?.let(allObjects::get)
    fun radius(shape: JsonObject): Pair<JsonElement?, JsonObject> =
        PenpotComponents.style(PenpotComponents.RadiusGroup, shape) to
            PenpotComponents.groupTokens(PenpotComponents.RadiusGroup, shape)
    val rootRadius: Pair<JsonElement?, JsonObject>? = mainRoot?.let(::radius)
    val changesRootRadius: Boolean = rootRadius != null && radius(copy) != rootRadius
    /**
     * [nested] is the component of the copy inside of the [copy] that has the layer, and
     * [isContent] says if it is in a list or a slot, where only the copies are drawn by their
     * component.
     */
    fun walk(id: String, nested: String?, isContent: Boolean = false) {
        val layer: JsonObject = objects[id] as? JsonObject ?: return
        // A swapped icon has another main, and the mark of the layer that it replaces
        val swapped: String? =
            layer.strings("touched").firstNotNullOfOrNull {
                it.removePrefix(PenpotComponents.SwapSlot).takeIf { slot -> slot != it }
            }
        val main: JsonObject = (swapped ?: layer.string("shapeRef"))?.let(allObjects::get) ?: return
        val name: String = main.string("name").orEmpty()
        if (layer.boolean("hidden") == true) {
            if (main.boolean("hidden") != true && !isContent) {
                layers +=
                    JsonObject(
                        buildMap {
                            put("name", JsonPrimitive(name))
                            put("hidden", JsonPrimitive(true))
                            nested?.let { put("component", JsonPrimitive(it)) }
                        }
                    )
            }
            return
        }
        // A layer hidden in its main that the copy shows
        if (main.boolean("hidden") == true && !isContent) {
            layers +=
                JsonObject(
                    buildMap {
                        put("name", JsonPrimitive(name))
                        put("shown", JsonPrimitive(true))
                        nested?.let { put("component", JsonPrimitive(it)) }
                    }
                )
        }
        val componentId: String? = layer.string("componentId")
        val kind: PenpotComponentKind? = componentId?.let {
            kinds[it] ?: PenpotComponentKind.Component
        }
        val children: List<String> = layer.strings("shapes").reversed()
        val isMarked: Boolean = PenpotComponents.ContentMarks.any(name.trim()::endsWith)
        if (kind == null && (isContent || isMarked)) {
            children.forEach { walk(it, nested, isContent = true) }
            return
        }
        if (kind == PenpotComponentKind.Component || (kind == null && nested != null)) {
            val component: String? =
                if (componentId == null) nested
                else components[componentId]?.let(PenpotComponents::fullName) ?: componentId
            children.forEach { walk(it, component) }
            return
        }
        if (nested != null || isContent || isMarked) return
        val isIcon: Boolean = kind == PenpotComponentKind.Icon
        // A drawing or a group in place has its own rules, in the component
        if (kind == null && layer.string("type") !in PenpotComponents.LayerTypes) return
        if (kind == PenpotComponentKind.Image) {
            val isResized: Boolean = PenpotComponents.resized(layer, main)
            val changesRadius: Boolean =
                !PenpotComponents.sameLayerStyle(PenpotComponents.RadiusGroup, layer, main)
            val keepsRootRadius: Boolean =
                changesRootRadius && !changesRadius && radius(main) == rootRadius
            val glow: String = PenpotLayerStyle.Glow.group
            val changesGlow: Boolean =
                PenpotPictureGlow.isMarked(main.string("name")) &&
                    !PenpotComponents.sameLayerStyle(glow, layer, main)
            val changed: List<String> =
                listOfNotNull(
                    PenpotComponents.RadiusGroup.takeIf { changesRadius },
                    glow.takeIf { changesGlow },
                )
            val corners: JsonObject? =
                overrides(
                    layer,
                    changed +
                        listOfNotNull(PenpotComponents.RadiusGroup.takeIf { keepsRootRadius }),
                )
            if (isResized || corners != null) {
                val picture: JsonObject =
                    if (isResized) resizedPicture(objects, layer, name, main)
                    else
                        JsonObject(
                            mapOf(
                                "name" to JsonPrimitive(name),
                                "type" to JsonPrimitive("image"),
                            )
                        )
                layers +=
                    JsonObject(
                        picture +
                            buildMap {
                                corners?.let { put("overrides", it) }
                                if (changed.isNotEmpty()) {
                                    put("touched", JsonArray(changed.map(::JsonPrimitive)))
                                }
                            }
                    )
            }
            return
        }
        if (kind != null && !isIcon) return
        val color: JsonObject? =
            if (isIcon) {
                colorOverride(
                    own = colors(objects, layer) to colors(objects, layer, byToken = false),
                    main = colors(allObjects, main) to colors(allObjects, main, byToken = false),
                )
            } else {
                colorOverride(
                    own =
                        PenpotComponents.fillColors(layer, byToken = true) to
                            PenpotComponents.fillColors(layer),
                    main =
                        PenpotComponents.fillColors(main, byToken = true) to
                            PenpotComponents.fillColors(main),
                )
            }
        val touched: List<String> =
            if (isIcon) emptyList()
            else
                PenpotComponents.layerStyleGroups(layer).filterNot {
                    PenpotComponents.sameLayerStyle(it, layer, main)
                }
        val isResized: Boolean = PenpotComponents.resized(layer, main)
        val stroke: JsonObject? =
            if (isIcon) strokeOverride(objects, layer, main, isResized) else null
        val type: String = if (isIcon) "icon" else layer.string("type").orEmpty()
        val followsRoot: Boolean =
            !isIcon &&
                changesRootRadius &&
                PenpotComponents.RadiusGroup !in touched &&
                radius(main) == rootRadius &&
                radius(main).second.isNotEmpty()
        val overrides: JsonObject? =
            overrides(
                layer,
                touched + listOfNotNull(PenpotComponents.RadiusGroup.takeIf { followsRoot }),
                isResized,
            )
        if (
            color != null ||
                touched.isNotEmpty() ||
                overrides != null ||
                isResized ||
                type in PenpotComponents.ContentTypes
        ) {
            layers +=
                JsonObject(
                    buildMap {
                        put("name", JsonPrimitive(name))
                        put("type", JsonPrimitive(type))
                        if (color != null) putAll(color)
                        if (touched.isNotEmpty()) {
                            put("touched", JsonArray(touched.map(::JsonPrimitive)))
                        }
                        overrides?.let { put("overrides", it) }
                        if (isResized) {
                            put("size", size(layer))
                            put("mainSize", sizeIn(layer, main))
                        }
                        stroke?.let { put("stroke", it) }
                    }
                )
        }
        if (!isIcon) children.forEach { walk(it, nested = null) }
    }
    copy.strings("shapes").reversed().forEach { walk(it, nested = null) }
    val recolors: Boolean = layers.any {
        "color" in it && it.string("type") in PenpotComponents.ContentTypes
    }
    return layers.filter { layer ->
        recolors ||
            listOf("color", "touched", "overrides", "size", "stroke", "hidden", "shown").any {
                it in layer
            }
    }
}

/**
 * A copy of an image inside a copy, as the photo of a thumbnail, that has another size than in its
 * component, with its `size`, the one in the component, and if it `covers` its board, as a photo
 * that a cover stretches to its size: it is as large as the board, or larger if the board clips it.
 */
internal fun PenpotShapeExtractor.resizedPicture(
    objects: JsonObject,
    layer: JsonObject,
    name: String,
    main: JsonObject,
): JsonObject {
    val board: JsonObject? = layer.string("parentId")?.let { objects[it] as? JsonObject }
    val covers: Boolean =
        board != null &&
            board.string("type") == "frame" &&
            listOf("width", "height").all { key ->
                val own: Double = layer.double(key) ?: return@all false
                val size: Double = board.double(key) ?: return@all false
                val isClipped: Boolean = board.boolean("showContent") != true
                own >= size - PenpotComponents.LayerSizeTolerance &&
                    (isClipped || own <= size + PenpotComponents.LayerSizeTolerance)
            }
    return JsonObject(
        buildMap {
            put("name", JsonPrimitive(name))
            put("type", JsonPrimitive("image"))
            put("size", size(layer))
            put("mainSize", size(main))
            if (covers) put("covers", JsonPrimitive(true))
        }
    )
}
