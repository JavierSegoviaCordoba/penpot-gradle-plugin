package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.abs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The values of the layers of a design that have no token, whichever the rest of the rules say of
 * them. They are found in the Penpot file, when it is read, as `{"height": {"value": 20}}`, so a
 * copy that draws what its component draws, with a value of its own instead of the token, is found
 * too: it won't follow its component when the token changes.
 *
 * The values that a layer takes from its place aren't here, as the size of one that fills, hugs or
 * is stretched by its constraints, nor the ones that a copy has as its component has them, without
 * a token too, which are of the component.
 */
internal object PenpotRawValues {

    /** The key of the layers of a board, or of the main of a component, with these values. */
    const val Key: String = "untokened"

    private const val Values: String = "values"

    /** The name that a copy gives to a layer, if it isn't the one of its component. */
    private const val GivenName: String = "givenName"

    /** What the values are, by their keys in Penpot, which are the ones of their tokens. */
    private val Kinds: Map<String, Pair<PenpotTokenHints.Kind, String>> =
        mapOf(
            "width" to (PenpotTokenHints.Kind.Size to "width"),
            "height" to (PenpotTokenHints.Kind.Size to "height"),
            "layoutItemMinW" to (PenpotTokenHints.Kind.Size to "minimum width"),
            "layoutItemMinH" to (PenpotTokenHints.Kind.Size to "minimum height"),
            "layoutItemMaxW" to (PenpotTokenHints.Kind.Size to "maximum width"),
            "layoutItemMaxH" to (PenpotTokenHints.Kind.Size to "maximum height"),
            "m1" to (PenpotTokenHints.Kind.Spacing to "top margin"),
            "m2" to (PenpotTokenHints.Kind.Spacing to "end margin"),
            "m3" to (PenpotTokenHints.Kind.Spacing to "bottom margin"),
            "m4" to (PenpotTokenHints.Kind.Spacing to "start margin"),
            "p1" to (PenpotTokenHints.Kind.Spacing to "top padding"),
            "p2" to (PenpotTokenHints.Kind.Spacing to "end padding"),
            "p3" to (PenpotTokenHints.Kind.Spacing to "bottom padding"),
            "p4" to (PenpotTokenHints.Kind.Spacing to "start padding"),
            "rowGap" to (PenpotTokenHints.Kind.Spacing to "gap between its rows"),
            "columnGap" to (PenpotTokenHints.Kind.Spacing to "gap between its columns"),
            "r1" to (PenpotTokenHints.Kind.Radius to "top start radius"),
            "r2" to (PenpotTokenHints.Kind.Radius to "top end radius"),
            "r3" to (PenpotTokenHints.Kind.Radius to "bottom end radius"),
            "r4" to (PenpotTokenHints.Kind.Radius to "bottom start radius"),
            "strokeWidth" to (PenpotTokenHints.Kind.Border to "stroke width"),
            "strokeColor" to (PenpotTokenHints.Kind.Color to "stroke color"),
            "fill" to (PenpotTokenHints.Kind.Color to "color"),
            ShadowKey to (PenpotTokenHints.Kind.Color to "shadow color"),
            "typography" to (PenpotTokenHints.Kind.Typography to "text style"),
        )

    /**
     * The layers of [root], the board of a screen or the main of a component, with values without a
     * token, each one with the names of the layers down to it, null without any. [objects] are the
     * layers of its page, and [mains] the ones of the library and of the file. The layers inside a
     * component that [isIcon] or [isImage] are its drawing, and [scrolls] says which components
     * scroll the layers that don't fit. If [root] [glows], its shadow takes the color of its
     * picture, as the one of a layer that glows.
     */
    fun of(
        root: JsonObject,
        objects: Map<String, JsonElement>,
        mains: Map<String, JsonObject>,
        isIcon: (componentId: String) -> Boolean,
        isImage: (componentId: String) -> Boolean,
        scrolls: (componentId: String) -> Boolean,
        glows: Boolean = false,
    ): JsonArray? {
        val rootId: String? = root.string("id")
        val found: MutableList<JsonObject> = mutableListOf()
        fun visit(shape: JsonObject, parent: JsonObject?, names: List<String>) {
            val component: String? = shape.string("componentId")?.takeIf { parent != null }
            val isDrawing: Boolean = component != null && isIcon(component)
            val isPicture: Boolean =
                component != null && isImage(component) ||
                    shape.objects("fills").any { it.containsKey("fillImage") }
            val main: JsonObject? = shape.string("shapeRef")?.let(mains::get)
            val slot: JsonObject? = slot(shape, mains)
            // The color of a glow is the one of its picture, and a board can cut all of a shadow
            val isShadowDrawn: Boolean =
                !(glows && parent == null) &&
                    listOf(shape, main, slot).none {
                        it?.facts?.glow != null
                    } &&
                    PenpotPictureGlow.isShadowSeen(shape, objects, rootId)
            val values: JsonObject =
                JsonObject(
                    values(
                        shape = shape,
                        parent = parent,
                        objects = objects,
                        main = main,
                        slot = slot,
                        isPicture = isPicture,
                        isScrolled = parent?.let { scrollsLayers(it, scrolls) } == true,
                        isShadowDrawn = isShadowDrawn,
                    ) + if (isDrawing) iconColor(shape, objects, mains) else emptyMap()
                )
            if (values.isNotEmpty()) {
                // A layer has the name of its component, and the Layers panel shows its own one
                val given: String = shape.string("name").orEmpty().trim()
                val renamed: Map<String, JsonPrimitive> =
                    if (names.isEmpty() || given == names.last()) emptyMap()
                    else mapOf(GivenName to JsonPrimitive(given))
                found +=
                    JsonObject(
                        mapOf(
                            "id" to JsonPrimitive(shape.string("id").orEmpty()),
                            "layer" to JsonArray(names.map(::JsonPrimitive)),
                            Values to JsonObject(values + renamed),
                        )
                    )
            }
            if (isDrawing || component != null && isImage(component)) return
            layers(shape, objects).forEach { layer ->
                visit(layer, shape, names + layerName(layer, mains))
            }
        }
        visit(root, null, emptyList())
        return JsonArray(found).takeIf { it.isNotEmpty() }
    }

    /** The layers that [of] writes in a board or in a main, with their values. */
    fun read(board: JsonObject): List<PenpotRawLayer> =
        board.objects(Key).map {
            PenpotRawLayer(
                id = it.string("id").orEmpty(),
                layer = it.strings("layer"),
                values = it.child(Values).orEmpty(),
            )
        }

    /** The visible layers of a board, in order. */
    private fun layers(board: JsonObject, objects: Map<String, JsonElement>): List<JsonObject> =
        board
            .strings("shapes")
            .reversed()
            .mapNotNull { objects[it] as? JsonObject }
            .filterNot {
                it.flag("hidden") == true ||
                    it.string("name").orEmpty().startsWith("hotspot", ignoreCase = true)
            }

    /** The name of a layer, the one of its component in a copy. */
    private fun layerName(shape: JsonObject, mains: Map<String, JsonObject>): String {
        val isCopy: Boolean = shape.string("componentId") != null
        val main: JsonObject? = if (isCopy) null else shape.string("shapeRef")?.let(mains::get)
        return (slot(shape, mains) ?: main ?: shape).string("name").orEmpty().trim()
    }

    /**
     * The layer of the component that has the place of a copy swapped for another one, in the copy
     * or in the main that it copies.
     */
    private fun slot(shape: JsonObject, mains: Map<String, JsonObject>): JsonObject? =
        generateSequence(shape) { layer -> layer.string("shapeRef")?.let(mains::get) }
            .take(MostNesting)
            .firstNotNullOfOrNull { layer ->
                layer
                    .strings("touched")
                    .firstOrNull { it.startsWith(SwapSlot) }
                    ?.removePrefix(SwapSlot)
                    ?.let(mains::get)
            }

    private fun scrollsLayers(board: JsonObject, scrolls: (String) -> Boolean): Boolean =
        board.string("componentId")?.let(scrolls) == true || board.facts.scrolls

    /** The color of the drawing of an icon, if some layer of it has no token. */
    private fun iconColor(
        icon: JsonObject,
        objects: Map<String, JsonElement>,
        mains: Map<String, JsonObject>,
    ): Map<String, JsonElement> {
        fun colors(shape: JsonObject): List<String> {
            val tokens: JsonObject = shape.child("appliedTokens").orEmpty()
            return listOf(
                    Triple("fills", "fillColor", "fill"),
                    Triple("strokes", "strokeColor", "strokeColor"),
                )
                .filter { (_, _, token) -> tokens.string(token) == null }
                .flatMap { (paints, color) ->
                    shape.objects(paints).mapNotNull { it.string(color)?.lowercase() }
                }
        }
        fun raw(shape: JsonObject): String? {
            val main: List<String> =
                shape.string("shapeRef")?.let(mains::get)?.let(::colors).orEmpty()
            return colors(shape).firstOrNull { it !in main }
                ?: layers(shape, objects).firstNotNullOfOrNull(::raw)
        }
        val color: String = layers(icon, objects).firstNotNullOfOrNull(::raw) ?: return emptyMap()
        return mapOf("fill" to JsonObject(mapOf("value" to JsonPrimitive(color))))
    }

    /**
     * The values without a token of [shape], a layer of [parent], or a board without it, whose size
     * is the one of its place. A layer of a copy has a [main], the one of the component, and a
     * [slot] if the copy was swapped for another one: the layer that has its place.
     */
    private fun values(
        shape: JsonObject,
        parent: JsonObject?,
        objects: Map<String, JsonElement>,
        main: JsonObject?,
        slot: JsonObject?,
        isPicture: Boolean,
        isScrolled: Boolean,
        isShadowDrawn: Boolean,
    ): Map<String, JsonElement> {
        if (shape.string("type") !in Types) return emptyMap()
        // The size of a layer named `fill` is the progress of its track
        val isProgress: Boolean =
            (slot ?: main ?: shape).string("name").orEmpty().trim().equals("fill", true)
        val hasPlaceSize: Boolean =
            parent == null ||
                isProgress ||
                isPicture && coversBoard(shape, parent) ||
                keepsProportion(shape)
        val mainValues: Map<String, JsonPrimitive> =
            main?.let { drawn(it, null, objects) }.orEmpty()
        val slotValues: Map<String, JsonPrimitive> =
            slot?.let { drawn(it, null, objects) }.orEmpty()
        return drawn(shape, parent, objects)
            .filterKeys { !(hasPlaceSize && it in SizeKeys) && token(shape, it) == null }
            .filterKeys { it != ShadowKey || isShadowDrawn }
            .mapNotNull { (key, value) ->
                // Its place, as its size, is the one of the slot of a swapped copy
                val isOfSlot: Boolean = slot != null && key in PlaceKeys
                val from: JsonObject? = if (isOfSlot) slot else main
                val given: JsonPrimitive? = (if (isOfSlot) slotValues else mainValues)[key]
                val token: String? = from?.let { token(it, key) }
                // What the component has without a token is a fault of the component, but a drawing
                // has its own colors, and its copy draws its shadow
                val isOfDrawing: Boolean = isPicture && key == ShadowKey
                if (token == null && isSame(given, value) && !isOfDrawing) return@mapNotNull null
                val isScroll: Boolean =
                    isScrolled && parent != null && isScroll(shape, parent, objects, key, value)
                key to
                    JsonObject(
                        buildMap {
                            put("value", value)
                            token?.let { put("token", JsonPrimitive(it)) }
                            if (isScroll) put("scroll", JsonPrimitive(true))
                        }
                    )
            }
            .toMap()
    }

    /** The lock of the proportion with an axis that fills: the other one follows it. */
    private fun keepsProportion(shape: JsonObject): Boolean =
        shape.flag("proportionLock") == true &&
            Sizes.any { (_, sizing, _) -> shape.string(sizing) == "fill" }

    /** The token of the value [key] of a layer. */
    private fun token(layer: JsonObject, key: String): String? {
        val tokens: JsonObject = layer.child("appliedTokens") ?: return null
        return (listOf(key) + TokenKeys[key].orEmpty()).firstNotNullOfOrNull(tokens::string)
    }

    /** What to say of each one of the [values] of a layer, by its key. */
    fun faults(values: JsonObject, hints: PenpotTokenHints): List<PenpotRawValueFault> =
        named(values)
            .filter { it.value.flag("scroll") != true }
            .map {
                PenpotRawValueFault(property = it.property, message = message(it, values, hints))
            }

    private fun message(named: Named, values: JsonObject, hints: PenpotTokenHints): String {
        val (name: String, value: JsonObject, kind: PenpotTokenHints.Kind) = named
        val number: Double? = value.double("value")
        val what: String =
            when {
                kind == PenpotTokenHints.Kind.Typography -> "its $name has no token"
                number != null -> "its $name is ${number.penpotFormat()} without a token"
                else -> "its $name is ${value.string("value")} without a token"
            }
        val token: String? = value.string("token")
        val given = "$what, and in its component it is `$token`"
        val fix: String =
            if (name == Kinds.getValue(ShadowKey).second) ShadowFix
            else if (kind == PenpotTokenHints.Kind.Color) hints.applyColor(value.string("value"))
            else hints.apply(kind, number)
        val isGiven: Boolean =
            token != null &&
                (value["value"] as? JsonPrimitive)?.let { hints.isValue(token, it) } == true
        val message: String =
            when {
                token == null -> "$what: $fix"
                isGiven -> "$given: apply it here too, or reset the copy"
                else -> "$given: reset the copy, or $fix"
            }
        val givenName: String = values.string(GivenName) ?: return message
        return "$message (the layer is called `$givenName` there)"
    }

    /** The lists that the drawing shows scrolled, which is read as the place where they are. */
    fun scrolled(values: JsonObject): List<String> =
        named(values)
            .filter { it.value.flag("scroll") == true }
            .map { (_, value) ->
                "drawn scrolled by ${abs(value.double("value") ?: 0.0).penpotFormat()}: read as " +
                    "the scroll position"
            }

    private data class Named(
        val name: String,
        val value: JsonObject,
        val kind: PenpotTokenHints.Kind,
        val property: String,
    )

    /** The [values] with their names; the four corners with one radius are one value. */
    private fun named(values: JsonObject): List<Named> {
        val corners: List<JsonObject> = Corners.mapNotNull(values::child)
        val isOneRadius: Boolean = corners.size == Corners.size && corners.distinct().size == 1
        return values.keys.mapNotNull { key ->
            val value: JsonObject = values.child(key) ?: return@mapNotNull null
            val (kind: PenpotTokenHints.Kind, name: String) = Kinds[key] ?: return@mapNotNull null
            when {
                !isOneRadius || key !in Corners -> Named(name, value, kind, property(key))
                key == Corners.first() -> Named("radius", value, kind, property(key))
                else -> null
            }
        }
    }

    /** The property of a [key], as `penpot-cli` calls it: see [PenpotLayerProperty]. */
    private fun property(key: String): String =
        when (key) {
            "fill" -> "color"
            "strokeColor" -> "line-color"
            "rowGap",
            "columnGap" -> "gap"
            in Corners -> "corners"
            in Paddings -> "padding"
            in Margins -> "margin"
            else -> key
        }

    /** The values that a layer has by itself, by the key of their token. */
    private fun drawn(
        shape: JsonObject,
        /** Null for a layer of a component, whose place doesn't matter to compare its values. */
        parent: JsonObject?,
        objects: Map<String, JsonElement>,
    ): Map<String, JsonPrimitive> {
        val found: MutableMap<String, JsonPrimitive> = linkedMapOf()
        fun add(key: String, value: Double?) {
            if (value != null && value != 0.0) found[key] = JsonPrimitive(value)
        }
        val isText: Boolean = shape.string("type") == "text"
        val inFlow: Boolean =
            parent == null ||
                parent.string("layout") == "flex" && shape.flag("layoutItemAbsolute") != true
        if (parent?.string("layout") != "grid") {
            for ((key: String, sizing: String, constraint: String) in Sizes) {
                val isFixed: Boolean = (shape.string(sizing) ?: "fix") == "fix"
                val isStretched: Boolean =
                    parent != null &&
                        !inFlow &&
                        (shape.string(constraint) in Stretch || isAsLargeAs(shape, parent, key))
                // The height of a text is the one of its lines
                val isOfText: Boolean =
                    isText && (key == "height" || shape.string("growType") == "auto-width")
                if (isFixed && !isStretched && !isOfText) add(key, shape.double(key))
            }
        }
        Limits.forEach { add(it, shape.double(it)) }
        if (inFlow) Margins.forEach { add(it, shape.child("layoutItemMargin")?.double(it)) }
        if (shape.string("layout") == "flex") {
            Paddings.forEach { add(it, shape.child("layoutPadding")?.double(it)) }
            val isColumn: Boolean = shape.string("layoutFlexDir").orEmpty().startsWith("column")
            val wraps: Boolean = shape.string("layoutWrapType") == "wrap"
            // The layers of a main are in its page, which can be another one
            if (parent == null || flowLayers(shape, objects).size > 1) {
                if (wraps || isColumn) add("rowGap", shape.child("layoutGap")?.double("rowGap"))
                if (wraps || !isColumn)
                    add("columnGap", shape.child("layoutGap")?.double("columnGap"))
            }
        }
        if (!isText) Corners.forEach { add(it, shape.double(it)) }
        shape.objects("strokes").singleOrNull()?.let { stroke ->
            val width: Double = stroke.double("strokeWidth") ?: 1.0
            add("strokeWidth", width)
            val color: String? = stroke.string("strokeColor")?.lowercase()
            if (width != 0.0 && color != null) found["strokeColor"] = JsonPrimitive(color)
        }
        if (isText) found["typography"] = JsonPrimitive("text")
        val fill: String? =
            if (isText) shape.child("content")?.let(::textColor)
            else shape.objects("fills").singleOrNull()?.string("fillColor")
        fill?.let { found["fill"] = JsonPrimitive(it.lowercase()) }
        shape
            .objects(ShadowKey)
            .firstOrNull { it.flag("hidden") != true }
            ?.child("color")
            ?.string("color")
            ?.let { found[ShadowKey] = JsonPrimitive(it.lowercase()) }
        return found
    }

    /** The layers of a board with a layout that take a place in it, in order. */
    private fun flowLayers(
        board: JsonObject,
        objects: Map<String, JsonElement>,
    ): List<JsonObject> = layers(board, objects).filter { it.flag("layoutItemAbsolute") != true }

    private fun textColor(content: JsonObject): String? =
        content.objects("fills").firstOrNull()?.string("fillColor")
            ?: content.string("fillColor")
            ?: content.objects("children").firstNotNullOfOrNull(::textColor)

    private fun isAsLargeAs(shape: JsonObject, parent: JsonObject, dimension: String): Boolean {
        val own: Double = shape.double(dimension) ?: return false
        val board: Double = parent.double(dimension) ?: return false
        return abs(own - board) <= Tolerance
    }

    /** A picture that its board crops: its size is the one that covers the board. */
    private fun coversBoard(shape: JsonObject, parent: JsonObject): Boolean =
        parent.string("layout") != "flex" &&
            listOf("width", "height").all { key ->
                (shape.double(key) ?: 0.0) >= (parent.double(key) ?: 0.0) - Tolerance
            }

    /**
     * The start margin of the first layer of a board that scrolls and clips it, if it takes it out
     * of the board: the drawing shows the list scrolled.
     */
    private fun isScroll(
        shape: JsonObject,
        parent: JsonObject,
        objects: Map<String, JsonElement>,
        key: String,
        value: JsonPrimitive,
    ): Boolean {
        val isColumn: Boolean = parent.string("layoutFlexDir").orEmpty().startsWith("column")
        val dimension: String = if (isColumn) "height" else "width"
        return key == (if (isColumn) "m1" else "m4") &&
            (value.content.toDoubleOrNull() ?: 0.0) < 0 &&
            shape === flowLayers(parent, objects).firstOrNull() &&
            parent.flag("showContent") != true &&
            (shape.double(dimension) ?: 0.0) > (parent.double(dimension) ?: 0.0)
    }

    private fun isSame(one: JsonPrimitive?, other: JsonPrimitive): Boolean {
        if (one == null) return false
        val number: Double = one.content.toDoubleOrNull() ?: return one == other
        return abs(number - (other.content.toDoubleOrNull() ?: return false)) <= Tolerance
    }

    private fun JsonObject?.orEmpty(): JsonObject = this ?: JsonObject(emptyMap())

    private const val ShadowKey: String = "shadow"

    private const val ShadowFix: String =
        "apply a shadow token to it, or, if it is the glow of a picture, say `effects.glow: reflection` " +
            "in the picture"

    private val Types: Set<String> = setOf("frame", "rect", "circle", "image", "text")

    private val Corners: List<String> = listOf("r1", "r2", "r3", "r4")

    private val Margins: List<String> = listOf("m1", "m2", "m3", "m4")

    private val Paddings: List<String> = listOf("p1", "p2", "p3", "p4")

    private val Limits: List<String> =
        listOf("layoutItemMinW", "layoutItemMinH", "layoutItemMaxW", "layoutItemMaxH")

    private val Sizes: List<Triple<String, String, String>> =
        listOf(
            Triple("width", "layoutItemHSizing", "constraintsH"),
            Triple("height", "layoutItemVSizing", "constraintsV"),
        )

    private val SizeKeys: Set<String> = Sizes.map { it.first }.toSet()

    /** What says where a layer is in its board, which a copy swapped for another one keeps. */
    private val PlaceKeys: Set<String> = SizeKeys + Limits + Margins

    private val Stretch: Set<String> = setOf("leftright", "topbottom", "scale")

    /** The other keys that Penpot applies the token of a value with. */
    private val TokenKeys: Map<String, List<String>> =
        mapOf(
            "strokeWidth" to
                listOf(
                    "strokeWidthTop",
                    "strokeWidthRight",
                    "strokeWidthBottom",
                    "strokeWidthLeft",
                )
        )

    private const val SwapSlot: String = "swap-slot-"

    private const val MostNesting: Int = 8

    private const val Tolerance: Double = 0.5
}
