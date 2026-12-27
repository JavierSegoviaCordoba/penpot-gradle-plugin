package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A shape of a component, with the properties the generator reads. */
internal class PenpotShape(private val json: JsonObject) {

    private val written = PenpotLinkMarks(json.string("name").orEmpty())

    /**
     * The links in the name of the layer, as `@navigate: Payments · Card`, which the screens have.
     */
    val linkMarks: List<String> = written.marks

    /** The marks in the name of a copy, as `email @enter: next`, which aren't its name. */
    private val copyName: PenpotCopyMarks? =
        if (json.string("component") != null) PenpotCopyMarks(written.name) else null

    /**
     * The marks in the name of a layer that is neither a copy nor a text, as `minus @clickable`,
     * which aren't its name.
     */
    private val layerName: PenpotCopyMarks? =
        if (json.string("component") == null && json.string("type") != "text") {
            PenpotCopyMarks(written.name)
        } else {
            null
        }

    /** The mark in the name of a text, as `title @lines: 2`, which isn't its name. */
    private val textName: PenpotTextMarks? =
        if (json.string("component") == null && json.string("type") == "text") {
            PenpotTextMarks(written.name)
        } else {
            null
        }

    val name: String = copyName?.name ?: layerName?.name ?: textName?.name ?: written.name

    /**
     * The marks in the name of a layer inside a main that isn't a copy, as `@clickable`; read them
     * with [PenpotMarks.ofLayer].
     */
    val layerMarks: List<String> = layerName?.marks.orEmpty()

    /**
     * The marks in the name of a copy, which say what only it is, as `@enter: next`; read them with
     * [PenpotMarks.ofCopy].
     */
    val copyMarks: List<String> = copyName?.marks.orEmpty()

    /**
     * The mark in the name of a text, as `@lines: 2`; read it with [PenpotMarks.ofText], or its
     * lines with [maxLines].
     */
    val textMarks: List<String> = textName?.marks.orEmpty()

    /** The most lines of a text, from the mark in its name, or null without it. */
    val maxLines: Int? = textName?.lines

    /** The typography token of the smallest size of a text that gets smaller, or null. */
    val shrink: String? = textName?.shrink

    /** The lines that it is cut to in the code: one that gets smaller takes all that it needs. */
    val linesOfCode: Int?
        get() = maxLines.takeIf { shrink == null }

    val type: String = json.string("type").orEmpty()
    val width: Double = json.double("width") ?: 0.0
    val height: Double = json.double("height") ?: 0.0
    val x: Double = json.double("x") ?: 0.0
    val y: Double = json.double("y") ?: 0.0

    val layout: String? = json.string("layout")

    /** A flex or a grid layout places its layers, the ones without an absolute position. */
    val hasFlow: Boolean = layout == "flex" || layout == "grid"

    /** The columns and the rows of a grid layout. */
    val gridColumns: List<PenpotGridTrack> =
        json.objects("layoutGridColumns").map(::PenpotGridTrack)
    val gridRows: List<PenpotGridTrack> = json.objects("layoutGridRows").map(::PenpotGridTrack)

    /** The cell of the grid layout of its board that this layer is in. */
    val gridCell: PenpotGridCell? = (json["gridCell"] as? JsonObject)?.let(::PenpotGridCell)

    // A grid is a row of columns: its `fr` columns take all the space, so nothing justifies them
    val flexDirection: String =
        if (layout == "grid") "row" else json.string("layoutFlexDir") ?: "row"
    val wrap: String? = if (layout == "grid") null else json.string("layoutWrapType")
    val justifyContent: String =
        if (layout == "grid") "start" else json.string("layoutJustifyContent") ?: "start"
    val alignItems: String = json.string("layoutAlignItems") ?: "start"
    val padding: Map<String, Double> = json.numbers("layoutPadding")
    val gap: Map<String, Double> = json.numbers("layoutGap")

    val horizontalSizing: String = json.string("layoutItemHSizing") ?: "fix"
    val verticalSizing: String = json.string("layoutItemVSizing") ?: "fix"
    val isAbsolute: Boolean = json.boolean("layoutItemAbsolute") == true

    /** The layers of a layout with a higher one are over the others; 0 without it. */
    val zIndex: Double = json.double("layoutItemZIndex") ?: 0.0
    val alignSelf: String? =
        if (gridCell != null) gridCell.alignSelf else json.string("layoutItemAlignSelf")

    /** The minimum and maximum sizes of a layer that fills or hugs. */
    val minWidth: Double? = json.double("layoutItemMinW")
    val maxWidth: Double? = json.double("layoutItemMaxW")
    val minHeight: Double? = json.double("layoutItemMinH")
    val maxHeight: Double? = json.double("layoutItemMaxH")
    val margin: Map<String, Double> = json.numbers("layoutItemMargin")
    val horizontalConstraint: String = json.string("constraintsH") ?: "left"
    val verticalConstraint: String = json.string("constraintsV") ?: "top"

    /** A copy without the stroke of its main, which its component draws with the layers. */
    val hidesStroke: Boolean =
        ((json["overrides"] as? JsonObject)?.get("strokes") as? JsonArray)?.isEmpty() == true

    /** Penpot's proportion lock: the layer keeps its aspect ratio when it is resized. */
    val proportionLock: Boolean = json.boolean("proportionLock") == true

    /** A board clips its layers to its bounds unless it shows its content, as Penpot does. */
    val clipsContent: Boolean = type == "frame" && json.boolean("showContent") != true

    val growType: String? = json.string("growType")

    /** The lines that Penpot draws of a text. */
    val lines: Int = json.double(PenpotTextLines.Key)?.toInt() ?: 1

    /** The words of the value of a field in a style of their own: see [PenpotStyledValues]. */
    val parts: List<PenpotShape> = json.objects(PenpotStyledValues.Parts).map(::PenpotShape)

    /** The names of the other words of that value. */
    val plainParts: List<String> = json.strings(PenpotStyledValues.Plain)

    /** The text of the design is a value, as an amount: see [PenpotTextLines.isValue]. */
    val isValue: Boolean = json.boolean(PenpotTextLines.ValueKey) == true
    val textStyles: List<Map<String, String>> =
        json["textStyles"]?.let { styles ->
            (styles as? JsonArray).orEmpty().mapNotNull { style ->
                (style as? JsonObject)?.mapValues { (_, value) ->
                    (value as? JsonPrimitive)?.contentOrNull.orEmpty()
                }
            }
        } ?: emptyList()

    val tokens: Map<String, String> =
        (json["appliedTokens"] as? JsonObject)
            ?.mapNotNull { (key, value) ->
                (value as? JsonPrimitive)?.contentOrNull?.let { key to it }
            }
            ?.toMap() ?: emptyMap()

    /**
     * The stroke width token: `strokeWidth`, or the token of the four sides, as Penpot applies it;
     * null if there is none or the sides have different ones.
     */
    val strokeWidthToken: String? =
        tokens["strokeWidth"]
            ?: listOf("strokeWidthTop", "strokeWidthRight", "strokeWidthBottom", "strokeWidthLeft")
                .map { tokens[it] }
                .distinct()
                .singleOrNull()

    val radius: Map<String, Double> =
        listOf("r1", "r2", "r3", "r4").associateWith { json.double(it) ?: 0.0 }

    /**
     * A fill token is a fill, even if the board has none in the themes that are active in Penpot.
     */
    val fills: List<JsonObject> =
        json.objects("fills").ifEmpty {
            if ("fill" in tokens && type != "text") listOf(JsonObject(emptyMap())) else emptyList()
        }

    /** The tokens of the color and the width of a stroke are one, as the fill token is a fill. */
    val strokes: List<JsonObject> =
        json.objects("strokes").ifEmpty {
            if ("strokeColor" in tokens && strokeWidthToken != null && type != "text") {
                listOf(JsonObject(emptyMap()))
            } else {
                emptyList()
            }
        }

    /** The visible shadow layers, in the order of Penpot's panel: the first one is on top. */
    val shadows: List<PenpotShadow> = json.objects("shadows").map(::PenpotShadow)
    val opacity: Double = json.double("opacity") ?: 1.0

    /** `the opacity` or `the blur` of the main of a copy that the copy changes, or null. */
    val mainEffects: String? = json.string(PenpotLayerEffects.OfMainKey)

    /** What a copy changes of the effects of its layers, as `the opacity of `glow``. */
    val layerEffects: List<String> = json.strings(PenpotLayerEffects.OfLayersKey)

    /** The layer blur and its type, as `layer-blur`, or null without one. */
    val blur: PenpotBlur? = (json["blur"] as? JsonObject)?.let(::PenpotBlur)
    val interactions: List<String> =
        (json["interactions"] as? JsonArray).orEmpty().mapNotNull {
            (it as? JsonPrimitive)?.contentOrNull
        }

    /**
     * How a layer inside a main is clicked: as a button with a click interaction in Penpot, or, a
     * board, with a link in its name, as `back @navigate: Home`; or as the `@clickable` mark in its
     * name says, as `minus @clickable: button`. Null if it isn't, or if its marks aren't valid.
     */
    val clicked: PenpotClickable? =
        when {
            "click" in interactions -> PenpotClickable.Button
            layerMarks.isEmpty() && linkMarks.isEmpty() -> null
            else ->
                PenpotMarks.ofLayer(layerMarks).takeIf { it.errors.isEmpty() }?.clickable
                    ?: PenpotClickable.Button.takeIf {
                        layerName != null && linkMarks.isNotEmpty() && type == "frame"
                    }
        }

    /** The component of a copy, by full name, and what it is. */
    val component: String? = json.string("component")
    val componentKind: PenpotComponentKind = PenpotComponentKind.of(json.string("componentKind"))

    /** The variant of a copy. */
    val copyProperties: Map<String, String> =
        (json["properties"] as? JsonObject).orEmpty().mapValues { (_, value) ->
            (value as? JsonPrimitive)?.contentOrNull.orEmpty()
        }

    /** The size of the main of a copy: a copy with the same size inherits it. */
    val mainWidth: Double? = json.double("mainWidth")
    val mainHeight: Double? = json.double("mainHeight")

    /** The box of the drawing of a copy that doesn't fill it: see [PenpotDrawnPicture]. */
    val drawn: JsonObject? = json[PenpotDrawnPicture.Key] as? JsonObject
    val touched: List<String> =
        (json["touched"] as? JsonArray).orEmpty().mapNotNull {
            (it as? JsonPrimitive)?.contentOrNull
        }

    /**
     * The colors of the fills and the strokes of a copy of an icon: the color token of each one, or
     * its value, as `#1c2b33`, without a token.
     */
    val colors: List<String> = json.strings("colors")

    /** The copy of an icon with a fill or a stroke that the drawing of the icon doesn't have. */
    val isRedrawn: Boolean = json.boolean("redrawn") == true

    /** The stroke of the copy of an icon, or null if it is in proportion to its size. */
    val iconStroke: PenpotIconStroke? = (json["iconStroke"] as? JsonObject)?.let(::PenpotIconStroke)

    /** The properties of the variant that a copy is of. */
    val copiedVariant: Map<String, String> =
        (json["variant"] as? JsonObject).orEmpty().mapValues {
            (it.value as? JsonPrimitive)?.contentOrNull.orEmpty()
        }

    /**
     * The layers of the component of a copy that have another style in the copy; see
     * [PenpotLayerOverride].
     */
    val layers: List<PenpotLayerOverride> = json.objects("layers").map(::PenpotLayerOverride)

    /** The texts inside of a copy with more lines than in their main, as a label that wraps. */
    val wrappedTexts: List<JsonObject> = json.objects("wrappedTexts")

    /**
     * The style a copy overrides, with values that differ from its main: its fills, strokes,
     * corners, shadows, gap, padding and their tokens, as a shape named as the copy; null without
     * overrides.
     */
    val overrides: PenpotShape? = (json["overrides"] as? JsonObject)?.let(::PenpotShape)

    /**
     * The style groups that a copy sets to the values of its main, but with other tokens, which can
     * have other values in other themes, and the tokens of the main by property.
     */
    val mainTokens: Map<String, Map<String, String>> =
        (json["mainTokens"] as? JsonObject).orEmpty().mapValues { (_, tokens) ->
            (tokens as? JsonObject)
                .orEmpty()
                .mapNotNull { (key, value) ->
                    (value as? JsonPrimitive)?.contentOrNull?.let { key to it }
                }
                .toMap()
        }

    /**
     * The layer is hidden in the main of its component, so only the copies that show it draw it: it
     * is optional, left out by default.
     */
    val isHidden: Boolean = json.boolean("hidden") == true

    /** The children in the order of Penpot's layers panel, the one of the flow of a layout. */
    val children: List<PenpotShape> = json.objects("children").map(::PenpotShape)

    /**
     * What [other], this layer in a state of its component, has different, without its layers, its
     * colors, its border and the text that it says, out of the [ignored] keys.
     */
    fun changesIn(other: PenpotShape, ignored: Set<String>): List<String> {
        fun tokens(shape: PenpotShape): Map<String, String> =
            shape.tokens.filterKeys { it != "fill" && !it.startsWith("stroke") }
        fun values(shape: PenpotShape): Map<String, JsonElement> =
            shape.json.filterKeys { it !in StateKeys && it !in ignored }
        fun <T> different(one: Map<String, T>, two: Map<String, T>): List<String> =
            (one.keys + two.keys).filter { one[it] != two[it] }
        val textStyles: Boolean =
            textStyles.map { it - "fill" } != other.textStyles.map { it - "fill" }
        return (different(tokens(this), tokens(other)) +
                different(values(this), values(other)) +
                listOfNotNull("textStyles".takeIf { textStyles }))
            .distinct()
            .sorted()
    }

    /** The children from the bottom to the top, as Penpot paints them. */
    val paintedChildren: List<PenpotShape> =
        children.reversed().inPaintOrder(layout, json.string("layoutFlexDir")) { it.zIndex }

    override fun toString(): String = "$type `$name`"
}
