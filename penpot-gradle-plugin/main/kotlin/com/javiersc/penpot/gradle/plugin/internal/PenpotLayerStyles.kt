package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.abs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * A style of a layer that a copy can change for another token. The component takes it as a
 * parameter, named after the layer and its [suffix], as `titleColor`, and the copy passes it.
 */
internal enum class PenpotLayerStyle(
    val suffix: String,
    /** What the documentation of the parameter says that it is. */
    val description: String,
    val type: String,
    /** The style group that Penpot changes in the copy. */
    val group: String,
) {
    Width("width", "width", "Dp?", PenpotComponents.SizeGroup),
    Height("height", "height", "Dp?", PenpotComponents.SizeGroup),
    Padding("padding", "padding", "PaddingValues?", "layout-padding"),
    Spacing("spacing", "space between the layers", "Dp?", "layout-gap"),
    Shape("shape", "shape of the corners", "Shape?", "radius-group"),
    Color("color", "color", "Color?", "fill-group"),
    Border("border", "stroke", "BorderStroke?", "stroke-group"),
    Text("text style", "text style", "TextStyle?", PenpotComponents.TextStyleGroup),
    /** The offset, the blur, the spread and the opacity of the glow of a picture. */
    Glow("glow", "shadows of the glow", "List<Shadow>?", "shadow-group"),
    /** The width of the stroke of an icon. */
    Stroke("stroke", "stroke width", "Dp?", "icon-stroke");

    /** The name of the parameter of [layer]. */
    fun parameter(layer: String): String = "$layer $suffix".toCamelName()

    /** What the parameter of [layer] is. */
    fun doc(layer: String): String =
        "the $description of `$layer`, or null for the one of the design."

    companion object {
        fun ofDoc(doc: String): PenpotLayerStyle? = entries.firstOrNull {
            doc.startsWith("the ${it.description} of `")
        }
    }
}

/**
 * The [style] of a [layer] of a [component] that a copy changes, or of its root if [layer] is
 * empty.
 */
internal data class PenpotStyledLayer(
    val component: String,
    val layer: String,
    val style: PenpotLayerStyle,
)

/** The styles that the copies of the screens change, whichever the component and the layer are. */
internal object PenpotLayerStyles {

    /** The styles that the copies of the screens change with a token. */
    fun inScreens(screensJson: String): Set<PenpotStyledLayer> {
        val root: JsonObject = Json.parseToJsonElement(screensJson) as JsonObject
        val mains: Map<String, List<JsonObject>> =
            root.child("components").orEmpty().mapValues { (_, variants) ->
                (variants as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            }
        val found: MutableSet<PenpotStyledLayer> = linkedSetOf()
        fun visit(
            layer: JsonObject,
            component: String?,
            isItem: Boolean = false,
            isInMonth: Boolean = false,
        ) {
            if (layer.flag("hidden") == true) return
            // An icon or an image is a layer of the component that has it
            val own: String? =
                layer
                    .child("copy")
                    ?.takeIf { it.string("group") !in DrawingGroups }
                    ?.string("component")
                    ?.takeIf(mains::containsKey)
            val owner: String? = own ?: component
            val isMonth: Boolean =
                if (own == null) isInMonth
                else {
                    val annotation: String? = layer.child("copy")?.string("annotation")
                    PenpotMarks(annotation).calendar == PenpotCalendarView.Month
                }
            if (owner != null) {
                val name: String = if (own != null) "" else layer.string("name").orEmpty().trim()
                val main: JsonObject? =
                    mains[owner].orEmpty().firstNotNullOfOrNull {
                        if (own != null) it else find(it, name)
                    }
                changes(layer, main, isMonth)
                    .filterValues { it }
                    .keys
                    .filter { own == null || it.group != PenpotComponents.SizeGroup }
                    .mapTo(found) { PenpotStyledLayer(owner, name, it) }
            }
            // The size of a copy inside another one is the one of its place in it
            if (own != null && component != null && !isItem) {
                changes(layer, null)
                    .filter { (style, hasToken) ->
                        hasToken && style.group == PenpotComponents.SizeGroup
                    }
                    .keys
                    .mapTo(found) {
                        PenpotStyledLayer(component, layer.string("name").orEmpty().trim(), it)
                    }
            }
            val isList: Boolean = layer.string("name").orEmpty().trim().endsWith("[]")
            layer.objects("children").forEach { visit(it, owner, isList, isMonth) }
        }
        root.objects("screens").forEach { screen -> screen.child("root")?.let { visit(it, null) } }
        return found
    }

    /**
     * The styles that a [layer] of a copy changes, and if each one has its token, as the code needs
     * one. [main] is the layer in its component. In the card of a month, [isMonth], the colors of
     * another month aren't a change: they are the ones of its date.
     */
    fun changes(
        layer: JsonObject,
        main: JsonObject?,
        isMonth: Boolean = false,
    ): Map<PenpotLayerStyle, Boolean> {
        val groups: List<String> = layer.strings(PenpotScreensExtractor.ChangedKey)
        val tokens: JsonObject = layer.child("appliedTokens").orEmpty()
        fun has(key: String): Boolean = tokens.string(key) != null
        fun none(key: String): Boolean = (layer.double(key) ?: 0.0) == 0.0
        return PenpotLayerStyle.entries
            .filter { it.group in groups && !(isMonth && followsMonth(layer, main, it)) }
            .mapNotNull { style ->
                val hasToken: Boolean =
                    when (style) {
                        PenpotLayerStyle.Width,
                        PenpotLayerStyle.Height -> {
                            val horizontal: Boolean = style == PenpotLayerStyle.Width
                            if (!isResized(layer, horizontal)) return@mapNotNull null
                            sizeToken(layer, horizontal) != null
                        }
                        PenpotLayerStyle.Padding ->
                            layer.child("layoutPadding").orEmpty().keys.all {
                                has(it) || (layer.child("layoutPadding")?.double(it) ?: 0.0) == 0.0
                            }
                        PenpotLayerStyle.Spacing -> {
                            val key: String = gapKey(layer)
                            has(key) || (layer.child("layoutGap")?.double(key) ?: 0.0) == 0.0
                        }
                        PenpotLayerStyle.Shape -> RadiusKeys.all { has(it) || none(it) }
                        PenpotLayerStyle.Color -> has("fill") || none("fills")
                        PenpotLayerStyle.Border -> {
                            val isSameKind: Boolean =
                                layer.string(StrokeKindKey) == main?.string(StrokeKindKey)
                            none("strokes") ||
                                has("strokeColor") && strokeWidth(layer) != null && isSameKind
                        }
                        // Its alignment isn't in its token
                        PenpotLayerStyle.Text ->
                            has("typography") &&
                                layer.flag(PenpotScreensExtractor.SameTypographyKey) != true
                        // The shadows of another layer are drawn by its component
                        PenpotLayerStyle.Glow ->
                            if (PenpotPictureGlow.ShadowsKey in layer) true
                            else return@mapNotNull null
                        PenpotLayerStyle.Stroke -> return@mapNotNull null
                    }
                style to hasToken
            }
            .toMap()
    }

    /** If the [style] of a [layer] is the one of [main] but for the month of its color. */
    fun followsMonth(layer: JsonObject, main: JsonObject?, style: PenpotLayerStyle): Boolean {
        val key: String =
            when (style) {
                PenpotLayerStyle.Color -> "fill"
                PenpotLayerStyle.Border -> "strokeColor"
                else -> return false
            }
        fun pattern(of: JsonObject?): String? =
            of?.child("appliedTokens")?.string(key)?.let(PenpotMonthTokens::of)?.pattern
        val isSame: Boolean = pattern(layer) != null && pattern(layer) == pattern(main)
        if (!isSame || style == PenpotLayerStyle.Color) return isSame
        return layer.string(StrokeKindKey) == main?.string(StrokeKindKey) &&
            strokeWidth(layer) == strokeWidth(main!!)
    }

    /**
     * The [style] that a [layer] of a copy changes without a token, and which one to apply, as `its
     * end padding is 12 without a token: apply a spacing token to it: `space.sm` is 12`. Null if it
     * has it.
     */
    fun withoutToken(
        layer: JsonObject,
        style: PenpotLayerStyle,
        hints: PenpotTokenHints,
    ): String? {
        val tokens: JsonObject = layer.child("appliedTokens").orEmpty()
        fun value(what: String, kind: PenpotTokenHints.Kind, value: Double?): String =
            "its $what is ${(value ?: 0.0).penpotFormat()} without a token: " +
                hints.apply(kind, value)
        fun side(
            values: JsonObject?,
            names: Map<String, String>,
            what: String,
            kind: PenpotTokenHints.Kind,
        ): String? =
            names.entries
                .firstOrNull { (key, _) ->
                    tokens.string(key) == null && (values?.double(key) ?: 0.0) != 0.0
                }
                ?.let { (key, name) -> value("$name $what", kind, values?.double(key)) }
        return when (style) {
            PenpotLayerStyle.Width,
            PenpotLayerStyle.Height -> {
                val horizontal: Boolean = style == PenpotLayerStyle.Width
                if (sizeToken(layer, horizontal) != null) null
                else
                    value(
                        style.description,
                        PenpotTokenHints.Kind.Size,
                        layer.double(style.description),
                    )
            }
            PenpotLayerStyle.Padding ->
                side(
                    layer.child("layoutPadding"),
                    PaddingSides,
                    "padding",
                    PenpotTokenHints.Kind.Spacing,
                )
            PenpotLayerStyle.Spacing ->
                side(
                    layer.child("layoutGap"),
                    mapOf(gapKey(layer) to "gap"),
                    "between its layers",
                    PenpotTokenHints.Kind.Spacing,
                )
            PenpotLayerStyle.Shape ->
                side(layer, RadiusCorners, "radius", PenpotTokenHints.Kind.Radius)
            PenpotLayerStyle.Color -> {
                val color: String? = layer.string(FillColorKey)
                "its color${color?.let { " $it" }.orEmpty()} has no token: ${hints.applyColor(color)}"
                    .takeIf { tokens.string("fill") == null }
            }
            PenpotLayerStyle.Border ->
                "its stroke has no token: apply a color token and a border width token to it"
                    .takeIf { tokens.string("strokeColor") == null || strokeWidth(layer) == null }
            PenpotLayerStyle.Text ->
                "its text style has no token: apply a typography token to it"
                    .takeIf { tokens.string("typography") == null }
            PenpotLayerStyle.Glow,
            PenpotLayerStyle.Stroke -> null
        }
    }

    /** The token of the size of a [layer], or of its least one if it hugs its content. */
    fun sizeToken(layer: JsonObject, horizontal: Boolean): String? {
        val tokens: JsonObject? = layer.child("appliedTokens")
        val sizing: String? =
            layer.string(if (horizontal) "layoutItemHSizing" else "layoutItemVSizing")
        return tokens?.string(
            when {
                sizing != PenpotItemSizes.Hug -> if (horizontal) "width" else "height"
                horizontal -> "layoutItemMinW"
                else -> "layoutItemMinH"
            }
        )
    }

    /** The token of the width of the stroke of a [layer], the one of its four sides. */
    fun strokeWidth(layer: JsonObject): String? {
        val tokens: JsonObject = layer.child("appliedTokens").orEmpty()
        return tokens.string("strokeWidth")
            ?: StrokeWidthKeys.map(tokens::string).distinct().singleOrNull()
    }

    /** The gap between the layers of a board along its flow. */
    fun gapKey(layer: JsonObject): String =
        if (layer.string("layoutFlexDir").orEmpty().startsWith("column")) "rowGap" else "columnGap"

    private fun isResized(layer: JsonObject, horizontal: Boolean): Boolean {
        val main: JsonObject = layer.child(PenpotScreensExtractor.MainSizeKey) ?: return false
        val dimension: String = if (horizontal) "width" else "height"
        val sizing: String? =
            layer.string(if (horizontal) "layoutItemHSizing" else "layoutItemVSizing")
        if (sizing == PenpotItemSizes.Fill) return false
        if (sizing == PenpotItemSizes.Hug) {
            // Its content gives it its size, over the least one
            val least: String = if (horizontal) "layoutItemMinW" else "layoutItemMinH"
            return main.containsKey(least)
        }
        val own: Double = layer.double(dimension) ?: return false
        val value: Double = main.double(dimension) ?: return false
        return abs(own - value) > SizeTolerance
    }

    /** The layers with one [name] of a [component] that a copy gives another [style] each. */
    fun differ(component: String, name: String, style: PenpotLayerStyle): String =
        "it changes the ${style.description} of a layer `$name` of `$component` and not of its other " +
            "layers with that name: give each layer a name of its own in the component, or change " +
            "them all the same"

    fun find(node: JsonObject, name: String): JsonObject? =
        node.objects("children").firstNotNullOfOrNull { child ->
            child.takeIf { it.string("name").orEmpty().trim() == name }
                ?: child.takeIf { it.child("copy") == null }?.let { find(it, name) }
        }

    /** How a stroke is drawn, as `outer dashed`, if it isn't a solid one inside its layer. */
    const val StrokeKindKey: String = "strokeKind"

    private val DrawingGroups: Set<String> =
        setOf(PenpotComponents.DefaultIconsGroup, PenpotComponents.DefaultImagesGroup)

    /** What a designer calls each style group of Penpot. */
    val GroupNames: Map<String, String> =
        mapOf(
            "fill-group" to "color",
            "stroke-group" to "stroke",
            "radius-group" to "corners",
            "shadow-group" to "shadow",
            "layout-gap" to "gap",
            "layout-padding" to "padding",
            PenpotComponents.TextStyleGroup to "text style",
            PenpotLayerEffects.OpacityGroup to "opacity",
            PenpotLayerEffects.BlurGroup to "blur",
        )

    /** The key of the width of each side of a stroke that isn't the same around its layer. */
    const val StrokeSidesKey: String = "strokeSides"

    /** The color of the fill of a layer without a token, as `#ffffff`. */
    const val FillColorKey: String = "fillColor"

    private val PaddingSides: Map<String, String> =
        mapOf("p1" to "top", "p2" to "end", "p3" to "bottom", "p4" to "start")

    private val RadiusCorners: Map<String, String> =
        mapOf("r1" to "top start", "r2" to "top end", "r3" to "bottom end", "r4" to "bottom start")

    private val RadiusKeys: Set<String> = RadiusCorners.keys

    private val StrokeWidthKeys: List<String> =
        listOf("strokeWidthTop", "strokeWidthRight", "strokeWidthBottom", "strokeWidthLeft")

    private const val SizeTolerance: Double = 0.5
}

private fun JsonObject?.orEmpty(): JsonObject = this ?: JsonObject(emptyMap())
