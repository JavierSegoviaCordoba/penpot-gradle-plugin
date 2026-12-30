package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal class PenpotShapeExtractor(
    internal val components: Map<String, JsonObject>,
    internal val kinds: Map<String, PenpotComponentKind>,
    /** The width and height of the main of each component, by component id. */
    internal val mainSizes: Map<String, Pair<JsonElement?, JsonElement?>>,
    /** The shapes of every page, by id, to find the main shape of a copy. */
    internal val allObjects: Map<String, JsonObject>,
) {
    /**
     * A layer of the main of a component. A layer hidden in the main is kept, with `hidden`, as the
     * copies that show it draw it: it is optional in its component.
     */
    fun shape(objects: JsonObject, shape: JsonObject, parent: JsonObject?): JsonObject? {
        val isHidden: Boolean = shape.boolean("hidden") == true
        if (isHidden && parent == null) return null
        val name: String = shape.string("name").orEmpty()
        if (name.startsWith(PenpotComponents.Hotspot, ignoreCase = true)) return null

        val componentId: String? = shape.string("componentId")
        val isCopy: Boolean = parent != null && componentId != null

        val out: MutableMap<String, JsonElement> = mutableMapOf()
        out["name"] = JsonPrimitive(name)
        shape.facts.json()?.let { out[PenpotFacts.Key] = it }
        out["type"] = JsonPrimitive(shape.string("type").orEmpty())
        if (isHidden) out["hidden"] = JsonPrimitive(true)
        shape["width"]?.let { out["width"] = it }
        shape["height"]?.let { out["height"] = it }
        PenpotComponents.Copied.forEach { key -> shape[key]?.let { out[key] = it } }
        // Kept only when they are on, as most layers don't have them
        listOf("proportionLock", "showContent").forEach { key ->
            if (shape.boolean(key) == true) out[key] = JsonPrimitive(true)
        }
        val inLayout: Boolean = parent?.string("layout") in PenpotComponents.Layouts
        if (parent != null && (!inLayout || shape.boolean("layoutItemAbsolute") == true)) {
            out["x"] = JsonPrimitive((shape.double("x") ?: 0.0) - (parent.double("x") ?: 0.0))
            out["y"] = JsonPrimitive((shape.double("y") ?: 0.0) - (parent.double("y") ?: 0.0))
            shape["constraintsH"]?.let { out["constraintsH"] = it }
            shape["constraintsV"]?.let { out["constraintsV"] = it }
        }
        // Penpot ignores it out of a layout
        val zIndex: Double = shape.double("layoutItemZIndex") ?: 0.0
        if (inLayout && zIndex != 0.0) out["layoutItemZIndex"] = JsonPrimitive(zIndex)
        parent?.let { gridCell(shape, it) }?.let { out["gridCell"] = it }
        if (isCopy) return copy(objects, shape, componentId, out)

        when (shape.string("layout")) {
            "flex" -> PenpotComponents.FlexKeys
            "grid" -> PenpotComponents.GridKeys
            else -> emptyList()
        }.forEach { key -> shape[key]?.let { out[key] = it } }
        shape.double("opacity")?.takeIf { it != 1.0 }?.let { out["opacity"] = JsonPrimitive(it) }
        val fills: List<JsonObject> = shape.objects("fills").map(::fill)
        if (fills.isNotEmpty()) out["fills"] = JsonArray(fills)
        val strokes: List<JsonObject> = shape.objects("strokes").map(::stroke)
        if (strokes.isNotEmpty()) out["strokes"] = JsonArray(strokes)
        val shadows: List<JsonObject> =
            shape.objects("shadow").filter { it.boolean("hidden") != true }.map(::shadow)
        if (shadows.isNotEmpty()) out["shadows"] = JsonArray(shadows)
        if (hidesShadow(shape)) {
            val tokens: JsonObject? = shape["appliedTokens"] as? JsonObject
            val visible: Map<String, JsonElement> =
                tokens.orEmpty().filterKeys {
                    it != "shadow"
                }
            if (visible.isEmpty()) out.remove("appliedTokens")
            else out["appliedTokens"] = JsonObject(visible)
        }
        val blur: JsonObject? = shape["blur"] as? JsonObject
        if (blur != null && blur.boolean("hidden") != true) {
            out["blur"] =
                JsonObject(
                    mapOf(
                        "type" to (blur["type"] ?: JsonNull),
                        "value" to (blur["value"] ?: JsonPrimitive(0)),
                    )
                )
        }
        val events: List<String> =
            shape.objects("interactions").mapNotNull { it.string("eventType") }.distinct().sorted()
        if (events.isNotEmpty()) out["interactions"] = JsonArray(events.map(::JsonPrimitive))
        (shape["content"] as? JsonObject)?.let { content ->
            out["textStyles"] = JsonArray(PenpotComponents.textStyles(content))
            PenpotTextLines.of(shape)?.let { out[PenpotTextLines.Key] = JsonPrimitive(it) }
            if (PenpotTextLines.isValue(texts(content))) {
                out[PenpotTextLines.ValueKey] = JsonPrimitive(true)
            }
        }

        val children: List<JsonObject> =
            shape.strings("shapes").reversed().mapNotNull { id ->
                (objects[id] as? JsonObject)?.let { child -> shape(objects, child, shape) }
            }
        if (children.isNotEmpty()) out["children"] = JsonArray(children)
        return JsonObject(out)
    }

    /**
     * The cell of the grid layout of [parent] that holds [shape]: its column and row, its spans and
     * its own alignment. Penpot keeps it in the grid, by the id of the cell.
     */
    internal fun gridCell(shape: JsonObject, parent: JsonObject): JsonObject? {
        if (parent.string("layout") != "grid") return null
        val id: String = shape.string("id") ?: return null
        val cell: JsonObject =
            (parent["layoutGridCells"] as? JsonObject)
                .orEmpty()
                .values
                .filterIsInstance<JsonObject>()
                .firstOrNull { id in it.strings("shapes") } ?: return null
        return JsonObject(
            buildMap {
                PenpotComponents.GridCellKeys.forEach { key -> cell[key]?.let { put(key, it) } }
                cell
                    .string("alignSelf")
                    ?.takeIf { it != "auto" }
                    ?.let { put("alignSelf", JsonPrimitive(it)) }
            }
        )
    }

    /**
     * A copy of a component is a parameter where it is used, so only its place, what it is, its
     * overrides, the size of its main (a copy with that size inherits it) and, for an icon, its
     * colors are kept: a change in the component doesn't change every component that uses it,
     * unless its size changes.
     */
    internal fun copy(
        objects: JsonObject,
        shape: JsonObject,
        componentId: String,
        out: MutableMap<String, JsonElement>,
    ): JsonObject {
        val placementTokens: Map<String, JsonElement> =
            (shape["appliedTokens"] as? JsonObject).orEmpty().filterKeys {
                it in PenpotComponents.CopyTokens
            }
        out.remove("appliedTokens")
        if (placementTokens.isNotEmpty()) out["appliedTokens"] = JsonObject(placementTokens)
        val component: JsonObject? = components[componentId]
        out["component"] = JsonPrimitive(component?.let(PenpotComponents::fullName) ?: componentId)
        val kind: PenpotComponentKind = kinds[componentId] ?: PenpotComponentKind.Component
        out["componentKind"] = JsonPrimitive(kind.key)
        val variant: Map<String, String> = component?.let(PenpotComponents::properties).orEmpty()
        if (variant.isNotEmpty()) {
            out["variant"] = JsonObject(variant.mapValues { JsonPrimitive(it.value) })
        }
        mainSizes[componentId]?.let { (width, height) ->
            width?.let { out["mainWidth"] = it }
            height?.let { out["mainHeight"] = it }
        }
        // A picture draws the shadows that its copy has, which can be the ones of its main,
        // unless
        // its board cuts all of them
        val hasShadows: Boolean =
            kind == PenpotComponentKind.Image &&
                ((shape["appliedTokens"] as? JsonObject)?.containsKey("shadow") == true ||
                    shape.facts.glow != null ||
                    PenpotPictureGlow.isShadowSeen(shape, objects))
        if (hasShadows) {
            val shadows: List<JsonObject> =
                shape.objects("shadow").filter { it.boolean("hidden") != true }.map(::shadow)
            if (shadows.isNotEmpty()) {
                out["shadows"] = JsonArray(shadows)
                (shape["appliedTokens"] as? JsonObject)?.get("shadow")?.let { token ->
                    out["appliedTokens"] = JsonObject(placementTokens + ("shadow" to token))
                }
            }
        }
        // Penpot marks a group as touched when it is set, even to the value of the main
        val main: JsonObject? = shape.string("shapeRef")?.let(allObjects::get)
        val effects: Map<String, JsonElement> = PenpotLayerEffects.of(shape, main)
        out += effects
        if (kind == PenpotComponentKind.Image && main != null) {
            PenpotDrawnPicture.of(shape, main, objects, allObjects)?.let {
                out[PenpotDrawnPicture.Key] = it
            }
        }
        if (PenpotLayerEffects.OpacityKey in effects) {
            (shape["appliedTokens"] as? JsonObject)?.string(PenpotLayerEffects.OpacityKey)?.let {
                token ->
                val opacity = mapOf(PenpotLayerEffects.OpacityKey to JsonPrimitive(token))
                val others: JsonObject? = out["appliedTokens"] as? JsonObject
                out["appliedTokens"] = JsonObject(others.orEmpty() + opacity)
            }
        }
        val (same: List<String>, touched: List<String>) =
            shape
                .strings("touched")
                .map { if (it.startsWith(PenpotComponents.SwapSlot)) "swap-slot" else it }
                .distinct()
                .sorted()
                .partition { group ->
                    main != null && PenpotComponents.sameStyle(group, shape, main)
                }
        if (touched.isNotEmpty()) out["touched"] = JsonArray(touched.map(::JsonPrimitive))
        // The same value with another token can be another value in another theme
        val mainTokens: Map<String, JsonObject> =
            same
                .filter { group ->
                    val own: JsonObject = PenpotComponents.groupTokens(group, shape)
                    own.isNotEmpty() && own != main?.let { PenpotComponents.groupTokens(group, it) }
                }
                .associateWith { group ->
                    main?.let { PenpotComponents.groupTokens(group, it) } ?: JsonObject(mapOf())
                }
        if (mainTokens.isNotEmpty()) out["mainTokens"] = JsonObject(mainTokens)
        overrides(shape, touched + mainTokens.keys)?.let { out["overrides"] = it }
        if (kind == PenpotComponentKind.Icon) {
            // A copy hidden in its main is an optional icon, read as it is drawn when shown
            val shown: JsonObject = JsonObject(shape - "hidden")
            val colors: List<String> = colors(objects, shown).distinct().sorted()
            if (colors.isNotEmpty()) out["colors"] = JsonArray(colors.map(::JsonPrimitive))
            val drawing: JsonObject? = component?.string("mainInstanceId")?.let(allObjects::get)
            if (drawing != null && paints(objects, shown) != paints(allObjects, drawing)) {
                out["redrawn"] = JsonPrimitive(true)
            }
            iconStroke(objects, shown, drawing)?.let { out["iconStroke"] = it }
        } else if (kind == PenpotComponentKind.Component) {
            val layerEffects: List<String> = layerEffects(objects, shape).distinct()
            if (layerEffects.isNotEmpty()) {
                out[PenpotLayerEffects.OfLayersKey] = JsonArray(layerEffects.map(::JsonPrimitive))
            }
            val layers: List<JsonObject> = layerOverrides(objects, shape)
            if (layers.isNotEmpty()) out["layers"] = JsonArray(layers)
            val texts: List<JsonObject> = wrappedTexts(objects, shape, componentId)
            if (texts.isNotEmpty()) out["wrappedTexts"] = JsonArray(texts)
        }
        return JsonObject(out)
    }

    /**
     * What the layers of a [copy] change of the opacity or the blur that they have in its
     * component, which draws them.
     */
    internal fun layerEffects(objects: JsonObject, copy: JsonObject): List<String> =
        copy.strings("shapes").reversed().flatMap { id ->
            val layer: JsonObject =
                (objects[id] as? JsonObject)?.takeIf { it.boolean("hidden") != true }
                    ?: return@flatMap emptyList()
            val swapped: String? =
                layer
                    .strings("touched")
                    .firstOrNull { it.startsWith(PenpotComponents.SwapSlot) }
                    ?.removePrefix(PenpotComponents.SwapSlot)
            val main: JsonObject? = (swapped ?: layer.string("shapeRef"))?.let(allObjects::get)
            val changes: List<String> =
                if (main == null) emptyList() else PenpotLayerEffects.changes(layer, main)
            val name: String = (main ?: layer).string("name").orEmpty().trim()
            changes.map { "${PenpotLayerEffects.names(listOf(it))} of `$name`" } +
                layerEffects(objects, layer)
        }
}
