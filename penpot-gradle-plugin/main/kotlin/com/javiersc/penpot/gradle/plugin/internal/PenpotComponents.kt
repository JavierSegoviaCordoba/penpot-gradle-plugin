package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.round
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** The Penpot groups of the [icons] and of the [images], the ones of the settings. */
internal data class PenpotDrawingGroups(
    val icons: String = PenpotComponents.DefaultIconsGroup,
    val images: String = PenpotComponents.DefaultImagesGroup,
) {

    /**
     * The group of a component by its [path], as the files of the design have it: the icons and the
     * images are in `Icons` and `Images`, whatever their groups are called, and nothing else is.
     */
    fun of(path: String): String =
        when (val group: String = path.substringBefore("/").trim()) {
            icons.trim() -> PenpotComponents.DefaultIconsGroup
            images.trim() -> PenpotComponents.DefaultImagesGroup
            PenpotComponents.DefaultIconsGroup,
            PenpotComponents.DefaultImagesGroup -> ""
            else -> group
        }
}

/** What a Penpot component is for the generator. */
internal enum class PenpotComponentKind(val key: String) {
    /** A UI component, generated as a composable. */
    Component("component"),
    /**
     * An icon of one color: an `ImageVector` where it is used, tinted with the color of the copy.
     */
    Icon("icon"),
    /** A drawing in its own colors, as an illustration or a logo: a `Painter` where it is used. */
    Image("image");

    companion object {
        fun of(key: String?): PenpotComponentKind =
            entries.firstOrNull { it.key == key } ?: Component
    }
}

/** A Penpot component, with one variant per component of its variant group. */
internal data class PenpotComponent(val name: String, val variants: List<PenpotVariant>) {

    /**
     * The marks of its annotation, which are the same in every variant, but `@clickable`: the ones
     * of the first variant that has it, as the others can be left without a click.
     */
    val marks: PenpotMarks =
        (variants.firstOrNull { it.marks.clickable != null } ?: variants.firstOrNull())?.marks
            ?: PenpotMarks(null)
}

/**
 * A variant, as `tone=accent`, its main shape, and the annotation of its Penpot component; a
 * component without variants has one.
 */
internal data class PenpotVariant(
    val properties: Map<String, String>,
    val root: PenpotShape,
    val annotation: String? = null,
    /** The marks that the build declares, besides the ones of [PenpotMarks]. */
    val customMarks: Set<String> = emptySet(),
    /**
     * In a code, the texts that the design puts in its cells without a character, by their state,
     * as `|` for `active`: empty ones are there too, so different ones are seen.
     */
    val cellTexts: Map<String, List<String>> = emptyMap(),
) {
    /** What its annotation says with a mark, as `@codegen: skip` or `@clickable: button`. */
    val marks: PenpotMarks = PenpotMarks(annotation, customMarks)

    /** Its properties, as `tone=accent`, for a message. */
    fun label(): String =
        properties.entries.joinToString(prefix = "`", postfix = "`") { "${it.key}=${it.value}" }
}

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

/**
 * A layer inside a copy of a component, by its [name] in the component: its [color] if it overrides
 * it, a token or a value without one, the one of the component, [mainColor], the other style groups
 * that it overrides, its [size] if it isn't its [mainSize] in the component, the [stroke] of an
 * icon if it is another one, and if it [isHidden], or [isShown] when its main hides it. A text or
 * an icon without them keeps its style. A hidden layer of a copy inside of the copy has the
 * [component] of that one. Its [overrides] are the values of its corners and its padding that a
 * component can take as parameters.
 */
internal class PenpotLayerOverride(json: JsonObject) {
    val name: String =
        PenpotCopyMarks(PenpotTextMarks(PenpotLinkMarks(json.string("name").orEmpty()).name).name)
            .name
    val color: String? = json.string("color")
    val mainColor: String? = json.string("mainColor")
    val touched: List<String> = json.strings("touched")
    val size: PenpotSize? = (json["size"] as? JsonObject)?.let(::PenpotSize)
    val mainSize: PenpotSize? = (json["mainSize"] as? JsonObject)?.let(::PenpotSize)
    val stroke: PenpotStrokeOverride? = (json["stroke"] as? JsonObject)?.let(::PenpotStrokeOverride)
    val overrides: PenpotShape? = (json["overrides"] as? JsonObject)?.let(::PenpotShape)

    /** A resized copy of an image that covers its board, as [size] says. */
    val covers: Boolean = json.boolean("covers") == true

    val isHidden: Boolean = json.boolean("hidden") == true

    /** The layer is hidden in its main, and the copy shows it. */
    val isShown: Boolean = json.boolean("shown") == true
    val component: String? = json.string("component")

    val isPicture: Boolean = json.string("type") == "image"

    /** A text or an icon, which has the content color of the component. */
    val isContent: Boolean = json.string("type") in setOf("text", "icon")
}

/**
 * The stroke of the copy of an icon that isn't the one of its component scaled to its size, as
 * Penpot keeps a stroke of 2 in an icon of 24 that is resized to 16: the [width] of its thickest
 * path and its [token], or why its drawing can't have it, [unsupported].
 */
internal class PenpotIconStroke(json: JsonObject) {
    val width: Double = json.double("width") ?: 0.0
    val token: String? = json.string("token")
    val unsupported: String? = json.string("unsupported")
}

/** The [width] of the stroke of an icon inside a copy, and the one in the component. */
internal class PenpotStrokeOverride(json: JsonObject) {
    val width: Double = json.double("width") ?: 0.0
    val mainWidth: Double = json.double("mainWidth") ?: 0.0
    val token: String? = json.string("token")

    /** The one of a resized icon that is scaled with its size, over the own one of its main. */
    val isScaled: Boolean = json.boolean("scaled") == true
}

/** The size of a layer. */
internal class PenpotSize(json: JsonObject) {
    val width: Double = json.double("width") ?: 0.0
    val height: Double = json.double("height") ?: 0.0
}

/** A column or a row of a grid layout, as `56fr`, `auto`, or a `fixed` or `percent` size. */
internal class PenpotGridTrack(json: JsonObject) {
    val type: String = json.string("type").orEmpty()
    val value: Double? = json.double("value")

    /** Penpot names `flex` the tracks in `fr`, which share the space that the others leave. */
    val isFraction: Boolean = type == "flex"
}

/** The cell of a grid layout that holds a layer, with its column and row from 1. */
internal class PenpotGridCell(json: JsonObject) {
    val column: Int = json.double("column")?.toInt() ?: 1
    val row: Int = json.double("row")?.toInt() ?: 1
    val columnSpan: Int = json.double("columnSpan")?.toInt() ?: 1
    val rowSpan: Int = json.double("rowSpan")?.toInt() ?: 1
    val alignSelf: String? = json.string("alignSelf")
}

/** A shadow layer of a shape, a drop or an inner shadow, with its color and opacity. */
internal class PenpotShadow(json: JsonObject) {
    val isInner: Boolean = json.string("style") == "inner-shadow"
    val offsetX: Double = json.double("offsetX") ?: 0.0
    val offsetY: Double = json.double("offsetY") ?: 0.0
    val blur: Double = json.double("blur") ?: 0.0
    val spread: Double = json.double("spread") ?: 0.0
    val color: String = json.string("color").orEmpty()
    val opacity: Double = json.double("opacity") ?: 1.0
}

/** The blur of a layer: Penpot's `layer-blur` is a Gaussian blur of its [value] as deviation. */
internal class PenpotBlur(json: JsonObject) {
    val type: String = json.string("type").orEmpty()
    val value: Double = json.double("value") ?: 0.0
}

/** What a state of a component can change of a layer, or the size that its texts give it. */
private val StateKeys: Set<String> =
    setOf(
        "appliedTokens",
        "children",
        "colors",
        "fills",
        "height",
        "layoutPadding",
        "lines",
        "name",
        "strokes",
        "text",
        "textStyles",
        "touched",
        "value",
        "width",
        "x",
        "y",
    )

private fun JsonObject.boolean(key: String): Boolean? = (get(key) as? JsonPrimitive)?.booleanOrNull

private fun JsonObject.numbers(key: String): Map<String, Double> =
    (get(key) as? JsonObject)
        ?.mapNotNull { (name, value) ->
            (value as? JsonPrimitive)?.doubleOrNull?.let { name to it }
        }
        ?.toMap() ?: emptyMap()

/**
 * The form of the components of a Penpot file: what the generator needs from `get-file`, sorted, so
 * a diff only shows what changed in the components.
 */
internal object PenpotComponents {

    const val DefaultIconsGroup: String = "Icons"

    const val DefaultImagesGroup: String = "Images"

    private const val Hotspot: String = "hotspot ·"

    /** The property of an icon with its name, as `home`. */
    const val IconName: String = "name"

    /** The Penpot keys that are kept as they are. */
    private val Copied: List<String> =
        listOf(
            "appliedTokens",
            "growType",
            "layoutItemAbsolute",
            "layoutItemAlignSelf",
            "layoutItemHSizing",
            "layoutItemMargin",
            "layoutItemMaxH",
            "layoutItemMaxW",
            "layoutItemMinH",
            "layoutItemMinW",
            "layoutItemVSizing",
            "r1",
            "r2",
            "r3",
            "r4",
        )

    /** The tokens of a copy that place it: its size, its limits, margin and corners. */
    private val CopyTokens: Set<String> =
        setOf(
            "width",
            "height",
            "layoutItemMaxH",
            "layoutItemMaxW",
            "layoutItemMinH",
            "layoutItemMinW",
            "m1",
            "m2",
            "m3",
            "m4",
            "r1",
            "r2",
            "r3",
            "r4",
        )

    private val FlexKeys: List<String> =
        listOf(
            "layout",
            "layoutAlignItems",
            "layoutFlexDir",
            "layoutGap",
            "layoutJustifyContent",
            "layoutPadding",
            "layoutWrapType",
        )

    private val GridKeys: List<String> =
        listOf(
            "layout",
            "layoutAlignItems",
            "layoutGap",
            "layoutGridColumns",
            "layoutGridRows",
            "layoutPadding",
        )

    private val GridCellKeys: List<String> = listOf("column", "row", "columnSpan", "rowSpan")

    private val TextStyleKeys: List<String> =
        listOf(
            "fontFamily",
            "fontSize",
            "fontStyle",
            "fontWeight",
            "letterSpacing",
            "lineHeight",
            "textAlign",
            "textDecoration",
            "textTransform",
        )

    /**
     * Keeps from a Penpot file, as `get-file` answers it in JSON, the UI components, their
     * annotations and the shapes of their main instances, with only the properties the generator
     * reads, and the drawings of the icons and the images, the components in the groups
     * [iconsGroup] and [imagesGroup]. Prototype hotspots (`hotspot · …`) are dropped, the layers
     * hidden in a main are kept with `hidden`, as they are optional in their component, and the
     * texts are not kept, only their styles.
     */
    fun extract(
        fileJson: String,
        iconsGroup: String = DefaultIconsGroup,
        imagesGroup: String = DefaultImagesGroup,
    ): String =
        extract(
            Json.parseToJsonElement(fileJson).asObject("the Penpot file"),
            iconsGroup,
            imagesGroup,
        )

    /** The same, of a [file] that is already read. */
    fun extract(
        file: JsonObject,
        iconsGroup: String = DefaultIconsGroup,
        imagesGroup: String = DefaultImagesGroup,
    ): String {
        val data: JsonObject =
            file["data"]?.asObject("the data of the Penpot file")
                ?: error("The Penpot file has no data")
        val pages: JsonObject = data["pagesIndex"]?.asObject("pagesIndex") ?: JsonObject(emptyMap())
        val components: Map<String, JsonObject> =
            (data["components"] as? JsonObject)
                .orEmpty()
                .mapValues { (id, component) -> component.asObject("the component $id") }
                .filterValues { (it["deleted"] as? JsonPrimitive)?.booleanOrNull != true }

        fun objectsOf(component: JsonObject): JsonObject? =
            (pages[component.string("mainInstancePage")] as? JsonObject)?.get("objects")
                as? JsonObject

        val kinds: Map<String, PenpotComponentKind> = components.mapValues { (_, component) ->
            when (group(component)) {
                iconsGroup.trim() -> PenpotComponentKind.Icon
                imagesGroup.trim() -> PenpotComponentKind.Image
                else -> PenpotComponentKind.Component
            }
        }

        val mainSizes: Map<String, Pair<JsonElement?, JsonElement?>> =
            components
                .mapNotNull { (id, component) ->
                    val main: JsonObject =
                        objectsOf(component)?.get(component.string("mainInstanceId")) as? JsonObject
                            ?: return@mapNotNull null
                    id to (main["width"] to main["height"])
                }
                .toMap()

        val allObjects: Map<String, JsonObject> =
            pages.values
                .flatMap { page ->
                    ((page as? JsonObject)?.get("objects") as? JsonObject).orEmpty().entries
                }
                .mapNotNull { (id, shape) -> (shape as? JsonObject)?.let { id to it } }
                .toMap()

        val extractor =
            Extractor(
                components = components,
                kinds = kinds,
                mainSizes = mainSizes,
                allObjects = allObjects,
            )
        val variants: Map<String, List<JsonObject>> =
            components
                .filter { (id, _) -> kinds[id] == PenpotComponentKind.Component }
                .mapNotNull { (_, component) ->
                    val objects: JsonObject = objectsOf(component) ?: return@mapNotNull null
                    val root: JsonObject =
                        objects[component.string("mainInstanceId")] as? JsonObject
                            ?: return@mapNotNull null
                    val shape: JsonObject =
                        extractor.shape(objects, root, parent = null) ?: return@mapNotNull null
                    val properties: Map<String, JsonElement> =
                        properties(component).mapValues { JsonPrimitive(it.value) }
                    val annotation: String? = annotation(component)
                    fullName(component) to
                        JsonObject(
                            buildMap {
                                put("properties", JsonObject(properties))
                                put("root", shape)
                                annotation?.let { put("annotation", JsonPrimitive(it)) }
                                val marks = PenpotMarks(annotation)
                                PenpotRawValues.of(
                                        root = root,
                                        glows = marks.glow != null || marks.shadowFromImage,
                                        objects = objects,
                                        mains = allObjects,
                                        isIcon = { kinds[it] == PenpotComponentKind.Icon },
                                        isImage = { kinds[it] == PenpotComponentKind.Image },
                                        scrolls = { id ->
                                            PenpotMarks(components[id]?.let(::annotation)).scroll !=
                                                null
                                        },
                                    )
                                    ?.let { put(PenpotRawValues.Key, it) }
                                if (PenpotMarks(annotation).textField == PenpotTextField.Code) {
                                    extractor.cellTexts(objects, root)?.let { put("cellTexts", it) }
                                }
                            }
                        )
                }
                .groupBy({ it.first }, { it.second })

        val output =
            JsonObject(
                mapOf(
                    "components" to
                        JsonObject(
                            variants.mapValues { (_, list) ->
                                JsonArray(list.sortedBy { it["properties"].toString() })
                            }
                        )
                )
            )

        fun drawings(kind: PenpotComponentKind): JsonObject =
            drawings(components.filterKeys { kinds[it] == kind }.values, kind, ::objectsOf)
        // The drawings have their own precision, as the offsets of the stops of a gradient
        val drawings: Map<String, JsonElement> =
            mapOf(
                    "icons" to drawings(PenpotComponentKind.Icon),
                    "images" to drawings(PenpotComponentKind.Image),
                )
                .filterValues { it.isNotEmpty() }
                .mapValues { it.value.sorted(decimals = 3) }
        val copies: Map<String, JsonElement> =
            mapOf(
                PenpotComponentFiles.Copies to
                    PenpotScreensExtractor.mains(
                        file,
                        PenpotDrawingGroups(iconsGroup, imagesGroup),
                    )
            )
        val all: Map<String, JsonElement> =
            output.sorted().asObject("the components") + copies + drawings
        return print(JsonObject(all.toSortedMap()))
    }

    /**
     * The drawings of the icons or the images, by component name. The variants of an icon with the
     * same name and the same drawing in other colors are one: the color is the one of each copy.
     */
    private fun drawings(
        components: Collection<JsonObject>,
        kind: PenpotComponentKind,
        objectsOf: (JsonObject) -> JsonObject?,
    ): JsonObject {
        class Entry(
            val annotation: String?,
            val shape: PenpotDrawingExtractor.Shape,
            val variants: MutableList<Map<String, String>>,
        )

        val entries: MutableMap<String, MutableList<Entry>> = sortedMapOf()
        components
            .sortedBy { component -> properties(component).values.joinToString() }
            .forEach { component ->
                val objects: JsonObject = objectsOf(component) ?: return@forEach
                val root: String = component.string("mainInstanceId") ?: return@forEach
                val isIcon: Boolean = kind == PenpotComponentKind.Icon
                val drawn: PenpotDrawingExtractor.Shape =
                    PenpotDrawingExtractor(objects, root, isImage = !isIcon).extract()
                        ?: return@forEach
                val shape: PenpotDrawingExtractor.Shape =
                    if (isIcon) drawn.withoutColor() else drawn
                val properties: Map<String, String> = properties(component)
                val annotation: String? = annotation(component)
                val list: MutableList<Entry> =
                    entries.getOrPut(fullName(component), ::mutableListOf)
                val same: Entry? = list.firstOrNull { entry ->
                    isIcon &&
                        entry.annotation == annotation &&
                        entry.variants.first()[IconName] == properties[IconName] &&
                        entry.shape.isSame(shape)
                }
                if (same != null) same.variants += properties
                else list += Entry(annotation, shape, mutableListOf(properties))
            }
        return JsonObject(
            entries.mapValues { (_, list) ->
                JsonArray(
                    list.map { entry ->
                        PenpotDrawingsJson.write(
                            entry.shape.drawing(entry.variants, entry.annotation)
                        )
                    }
                )
            }
        )
    }

    /** The properties of a variant, in the order they have in Penpot. */
    private fun properties(component: JsonObject): Map<String, String> =
        component.objects("variantProperties").associate { property ->
            property.string("name").orEmpty() to property.string("value").orEmpty()
        }

    private fun annotation(component: JsonObject): String? =
        component.string("annotation")?.trim()?.takeIf(String::isNotEmpty)

    /** The icons and the images of the JSON, sorted by name. */
    fun parseDrawings(json: String, customMarks: Set<String> = emptySet()): PenpotDrawings {
        val root: JsonObject = Json.parseToJsonElement(json).asObject("the components file")
        fun drawn(key: String): List<PenpotDrawnComponent> =
            (root[key] as? JsonObject)
                .orEmpty()
                .entries
                .sortedBy { it.key }
                .map { (name, drawings) ->
                    PenpotDrawnComponent(
                        name = name,
                        drawings =
                            drawings.asArray("the drawings of $name").map {
                                PenpotDrawingsJson.read(
                                    it.asObject("a drawing of $name"),
                                    customMarks,
                                )
                            },
                    )
                }
        return PenpotDrawings(icons = drawn("icons"), images = drawn("images"))
    }

    /** [shape] without the layers hidden in it. */
    private fun withoutHidden(shape: JsonObject): JsonObject {
        val children: List<JsonObject> =
            shape.objects("children").filter { it.boolean("hidden") != true }.map(::withoutHidden)
        return if ("children" !in shape) shape
        else JsonObject(shape + ("children" to JsonArray(children)))
    }

    /**
     * The components of the JSON, sorted by name, with the [customMarks] of the build in their
     * annotations. The layers hidden in the main of a component are optional in it, see
     * [PenpotShape.isHidden], except in an official Material one. [typography] gives the typography
     * token of a style: see [PenpotStrongWords].
     */
    fun parse(
        json: String,
        customMarks: Set<String> = emptySet(),
        typography: (JsonObject) -> String? = { null },
    ): List<PenpotComponent> {
        val root: JsonObject = Json.parseToJsonElement(json).asObject("the components file")
        val components: JsonObject =
            root["components"]?.asObject("components") ?: JsonObject(emptyMap())
        return components.entries
            .sortedBy { it.key }
            .map { (name, variants) ->
                PenpotComponent(
                    name = name,
                    variants =
                        variants.asArray("the variants of $name").map { element ->
                            val variant: JsonObject = element.asObject("a variant of $name")
                            val annotation: String? = variant.string("annotation")
                            val root: JsonObject =
                                variant["root"]?.asObject("the root of $name")
                                    ?: error("A variant of $name has no root")
                            // An official Material component draws what its main shows
                            val isMaterial: Boolean =
                                PenpotMarks(annotation, customMarks).material != null
                            PenpotVariant(
                                properties =
                                    (variant["properties"] as? JsonObject).orEmpty().mapValues {
                                        (it.value as? JsonPrimitive)?.contentOrNull.orEmpty()
                                    },
                                root =
                                    PenpotShape(
                                        when {
                                            isMaterial -> withoutHidden(root)
                                            PenpotStyledValues.isField(annotation, customMarks) ->
                                                PenpotStyledValues.joined(root, typography)
                                            else -> root
                                        }
                                    ),
                                annotation = annotation,
                                customMarks = customMarks,
                                cellTexts =
                                    (variant["cellTexts"] as? JsonObject).orEmpty().mapValues {
                                        (_, texts) ->
                                        texts.asArray("the texts of a cell of $name").map {
                                            (it as? JsonPrimitive)?.contentOrNull.orEmpty()
                                        }
                                    },
                            )
                        },
                )
            }
    }

    private fun fullName(component: JsonObject): String {
        val path: String = component.string("path").orEmpty().trim()
        val name: String = component.string("name").orEmpty().trim()
        return if (path.isEmpty()) name else "$path / $name"
    }

    /** The group of a component, the first part of its path, as `Icons` for `Icons / icon`. */
    private fun group(component: JsonObject): String =
        component.string("path").orEmpty().substringBefore("/").trim()

    private class Extractor(
        private val components: Map<String, JsonObject>,
        private val kinds: Map<String, PenpotComponentKind>,
        /** The width and height of the main of each component, by component id. */
        private val mainSizes: Map<String, Pair<JsonElement?, JsonElement?>>,
        /** The shapes of every page, by id, to find the main shape of a copy. */
        private val allObjects: Map<String, JsonObject>,
    ) {

        /**
         * A layer of the main of a component. A layer hidden in the main is kept, with `hidden`, as
         * the copies that show it draw it: it is optional in its component.
         */
        fun shape(objects: JsonObject, shape: JsonObject, parent: JsonObject?): JsonObject? {
            val isHidden: Boolean = shape.boolean("hidden") == true
            if (isHidden && parent == null) return null
            val name: String = shape.string("name").orEmpty()
            if (name.startsWith(Hotspot, ignoreCase = true)) return null

            val componentId: String? = shape.string("componentId")
            val isCopy: Boolean = parent != null && componentId != null

            val out: MutableMap<String, JsonElement> = mutableMapOf()
            out["name"] = JsonPrimitive(name)
            out["type"] = JsonPrimitive(shape.string("type").orEmpty())
            if (isHidden) out["hidden"] = JsonPrimitive(true)
            shape["width"]?.let { out["width"] = it }
            shape["height"]?.let { out["height"] = it }
            Copied.forEach { key -> shape[key]?.let { out[key] = it } }
            // Kept only when they are on, as most layers don't have them
            listOf("proportionLock", "showContent").forEach { key ->
                if (shape.boolean(key) == true) out[key] = JsonPrimitive(true)
            }
            val inLayout: Boolean = parent?.string("layout") in Layouts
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
                "flex" -> FlexKeys
                "grid" -> GridKeys
                else -> emptyList()
            }.forEach { key -> shape[key]?.let { out[key] = it } }
            shape
                .double("opacity")
                ?.takeIf { it != 1.0 }
                ?.let { out["opacity"] = JsonPrimitive(it) }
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
                shape
                    .objects("interactions")
                    .mapNotNull { it.string("eventType") }
                    .distinct()
                    .sorted()
            if (events.isNotEmpty()) out["interactions"] = JsonArray(events.map(::JsonPrimitive))
            (shape["content"] as? JsonObject)?.let { content ->
                out["textStyles"] = JsonArray(textStyles(content))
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
         * The cell of the grid layout of [parent] that holds [shape]: its column and row, its spans
         * and its own alignment. Penpot keeps it in the grid, by the id of the cell.
         */
        private fun gridCell(shape: JsonObject, parent: JsonObject): JsonObject? {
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
                    GridCellKeys.forEach { key -> cell[key]?.let { put(key, it) } }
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
        private fun copy(
            objects: JsonObject,
            shape: JsonObject,
            componentId: String,
            out: MutableMap<String, JsonElement>,
        ): JsonObject {
            val placementTokens: Map<String, JsonElement> =
                (shape["appliedTokens"] as? JsonObject).orEmpty().filterKeys {
                    it in CopyTokens
                }
            out.remove("appliedTokens")
            if (placementTokens.isNotEmpty()) out["appliedTokens"] = JsonObject(placementTokens)
            val component: JsonObject? = components[componentId]
            out["component"] = JsonPrimitive(component?.let(::fullName) ?: componentId)
            val kind: PenpotComponentKind = kinds[componentId] ?: PenpotComponentKind.Component
            out["componentKind"] = JsonPrimitive(kind.key)
            val variant: Map<String, String> = component?.let(::properties).orEmpty()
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
                        PenpotPictureGlow.isMarked(shape.string("name")) ||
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
                (shape["appliedTokens"] as? JsonObject)
                    ?.string(PenpotLayerEffects.OpacityKey)
                    ?.let { token ->
                        val opacity = mapOf(PenpotLayerEffects.OpacityKey to JsonPrimitive(token))
                        val others: JsonObject? = out["appliedTokens"] as? JsonObject
                        out["appliedTokens"] = JsonObject(others.orEmpty() + opacity)
                    }
            }
            val (same: List<String>, touched: List<String>) =
                shape
                    .strings("touched")
                    .map { if (it.startsWith(SwapSlot)) "swap-slot" else it }
                    .distinct()
                    .sorted()
                    .partition { group -> main != null && sameStyle(group, shape, main) }
            if (touched.isNotEmpty()) out["touched"] = JsonArray(touched.map(::JsonPrimitive))
            // The same value with another token can be another value in another theme
            val mainTokens: Map<String, JsonObject> =
                same
                    .filter { group ->
                        val own: JsonObject = groupTokens(group, shape)
                        own.isNotEmpty() && own != main?.let { groupTokens(group, it) }
                    }
                    .associateWith { group ->
                        main?.let { groupTokens(group, it) } ?: JsonObject(mapOf())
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
                    out[PenpotLayerEffects.OfLayersKey] =
                        JsonArray(layerEffects.map(::JsonPrimitive))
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
        private fun layerEffects(objects: JsonObject, copy: JsonObject): List<String> =
            copy.strings("shapes").reversed().flatMap { id ->
                val layer: JsonObject =
                    (objects[id] as? JsonObject)?.takeIf { it.boolean("hidden") != true }
                        ?: return@flatMap emptyList()
                val swapped: String? =
                    layer
                        .strings("touched")
                        .firstOrNull { it.startsWith(SwapSlot) }
                        ?.removePrefix(SwapSlot)
                val main: JsonObject? = (swapped ?: layer.string("shapeRef"))?.let(allObjects::get)
                val changes: List<String> =
                    if (main == null) emptyList() else PenpotLayerEffects.changes(layer, main)
                val name: String = (main ?: layer).string("name").orEmpty().trim()
                changes.map { "${PenpotLayerEffects.names(listOf(it))} of `$name`" } +
                    layerEffects(objects, layer)
            }

        /**
         * The texts inside of a [copy] that Penpot draws on more lines than in their main, by the
         * name of their layer in the component and variant of [componentId]. A copy inside of the
         * copy has its own.
         */
        private fun wrappedTexts(
            objects: JsonObject,
            copy: JsonObject,
            componentId: String,
        ): List<JsonObject> =
            copy.strings("shapes").reversed().flatMap { id ->
                val layer: JsonObject = objects[id] as? JsonObject ?: return@flatMap emptyList()
                if (layer.boolean("hidden") == true) return@flatMap emptyList()
                val main: JsonObject? = layer.string("shapeRef")?.let(allObjects::get)
                val lines: Int? = PenpotTextLines.of(layer)
                val isWrapped: Boolean =
                    main != null && lines != null && lines > (PenpotTextLines.of(main) ?: 1)
                val component: JsonObject? = components[componentId]
                val own: JsonObject? =
                    if (!isWrapped || component == null) null
                    else
                        JsonObject(
                            mapOf(
                                "name" to JsonPrimitive(main?.string("name").orEmpty()),
                                "component" to JsonPrimitive(fullName(component)),
                                "properties" to
                                    JsonObject(
                                        properties(component).mapValues { JsonPrimitive(it.value) }
                                    ),
                                PenpotTextLines.Key to JsonPrimitive(lines),
                            )
                        )
                listOfNotNull(own) +
                    wrappedTexts(objects, layer, layer.string("componentId") ?: componentId)
            }

        /**
         * The texts of the cells of the code [root] in the [EmptyCellStates], by their state: the
         * ones of its copies, or the one of the variant of the cell if no copy has that state. The
         * character of a filled cell is an example. Null if it has no board of cells.
         */
        fun cellTexts(objects: JsonObject, root: JsonObject): JsonObject? {
            fun children(shape: JsonObject): List<JsonObject> =
                shape
                    .strings("shapes")
                    .mapNotNull { objects[it] as? JsonObject }
                    .filter { it.boolean("hidden") != true }
            fun componentOf(shape: JsonObject): JsonObject? =
                components[shape.string("componentId")]
            fun cells(board: JsonObject): List<JsonObject> {
                val layers: List<JsonObject> = children(board)
                val names: List<String?> = layers.map { componentOf(it)?.let(::fullName) }
                if (layers.size > 1 && names.distinct().singleOrNull() != null) return layers
                return layers
                    .filter { it.string("componentId") == null }
                    .firstNotNullOfOrNull { layer -> cells(layer).takeIf { it.isNotEmpty() } }
                    .orEmpty()
            }
            fun state(component: JsonObject?): String? = component?.let {
                properties(it).values.singleOrNull()?.trim()?.lowercase()
            }
            val copies: List<JsonObject> = cells(root)
            val cell: String =
                copies.firstOrNull()?.let(::componentOf)?.let(::fullName) ?: return null
            val texts: Map<String, JsonElement> =
                EmptyCellStates.mapNotNull { state ->
                        val own: List<JsonObject> = copies.filter {
                            state(componentOf(it)) == state
                        }
                        val shapes: List<JsonObject> = own.ifEmpty {
                            components.values
                                .filter { fullName(it) == cell && state(it) == state }
                                .mapNotNull { allObjects[it.string("mainInstanceId")] }
                        }
                        val found: List<String> = shapes.map { text(it) }.distinct().sorted()
                        if (found.isEmpty()) null
                        else state to JsonArray(found.map(::JsonPrimitive))
                    }
                    .toMap()
            return JsonObject(texts)
        }

        /** What the [content] of a text says. */
        private fun texts(content: JsonObject): String =
            content.string("text")
                ?: content.objects("children").joinToString("", transform = ::texts)

        /** The text in [shape], empty if it is blank, as Penpot has no empty texts. */
        private fun text(shape: JsonObject): String {
            fun all(layer: JsonObject): String =
                if (layer.boolean("hidden") == true) ""
                else
                    (layer["content"] as? JsonObject)?.let(::texts).orEmpty() +
                        layer.strings("shapes").joinToString("") { id ->
                            allObjects[id]?.let(::all).orEmpty()
                        }
            return all(shape).ifBlank { "" }
        }

        /** If each layer of the drawing of an icon has a fill and a stroke, in its order. */
        private fun paints(
            objects: Map<String, JsonElement>,
            shape: JsonObject,
        ): List<Pair<Boolean, Boolean>> =
            if (shape.boolean("hidden") == true) emptyList()
            else if (shape.strings("shapes").isEmpty())
                listOf(shape.objects("fills").isNotEmpty() to shape.objects("strokes").isNotEmpty())
            else
                shape.strings("shapes").flatMap { id ->
                    (objects[id] as? JsonObject)?.let { paints(objects, it) }.orEmpty()
                }

        /** A stroke of a path of an icon. */
        private inner class IconStroke(shape: JsonObject, stroke: JsonObject) {
            val width: Double = stroke.double("strokeWidth") ?: 1.0
            val alignment: String = stroke.string("strokeAlignment") ?: "center"
            val token: String? =
                (shape["appliedTokens"] as? JsonObject)?.let { tokens ->
                    tokens.string("strokeWidth")
                        ?: StrokeWidthSides.map(tokens::string).distinct().singleOrNull()
                }
        }

        /** The strokes of the paths of an icon, in its order. */
        private fun iconStrokes(
            objects: Map<String, JsonElement>,
            shape: JsonObject,
        ): List<IconStroke> =
            if (shape.boolean("hidden") == true) emptyList()
            else
                shape.objects("strokes").map { IconStroke(shape, it) } +
                    shape.strings("shapes").flatMap { id ->
                        (objects[id] as? JsonObject)?.let { iconStrokes(objects, it) }.orEmpty()
                    }

        /**
         * The stroke of the copy of an icon, [shape]: Penpot keeps its width when the copy is
         * resized, and the code scales the [drawing] of its component with its strokes. Null if
         * both are the same, or without strokes.
         */
        private fun iconStroke(
            objects: JsonObject,
            shape: JsonObject,
            drawing: JsonObject?,
        ): JsonObject? {
            val strokes: List<IconStroke> = iconStrokes(objects, shape)
            val width: Double = strokes.maxOfOrNull { it.width } ?: return null
            val tokens: List<String?> = strokes.map { it.token }.distinct()
            val main: List<IconStroke> = drawing?.let { iconStrokes(allObjects, it) }.orEmpty()
            val isSameDrawing: Boolean = drawing == null || main.size == strokes.size
            val mainWidth: Double = main.maxOfOrNull { it.width } ?: 0.0
            fun scale(key: String): Double? {
                val own: Double = shape.double(key) ?: return null
                return drawing?.double(key)?.takeIf { it > 0.0 }?.let { own / it }
            }
            val scale: Double? = listOfNotNull(scale("width"), scale("height")).minOrNull()
            fun isScaledBy(factor: Double): Boolean =
                isSameDrawing &&
                    strokes.zip(main).all { (own, main) ->
                        abs(own.width - main.width * factor) <= StrokeTolerance
                    }
            val isProportional: Boolean =
                drawing != null && scale != null && isScaledBy(scale) && tokens == listOf(null)
            if (isProportional) return null
            val unsupported: String? =
                when {
                    width <= 0.0 -> "a stroke without width"
                    !isSameDrawing -> "another number of strokes than the icon"
                    strokes.any { it.alignment != "center" } -> "a stroke that isn't centered"
                    tokens.size > 1 -> "strokes with different width tokens"
                    drawing != null && !isScaledBy(width / mainWidth) ->
                        "strokes that don't have the proportion of the ones of the icon"
                    else -> null
                }
            return JsonObject(
                buildMap {
                    put("width", JsonPrimitive(width))
                    tokens.singleOrNull()?.let { put("token", JsonPrimitive(it)) }
                    unsupported?.let { put("unsupported", JsonPrimitive(it)) }
                }
            )
        }

        /** The stroke of an icon inside a copy, [layer], if it isn't the one of its [main]. */
        private fun strokeOverride(
            objects: JsonObject,
            layer: JsonObject,
            main: JsonObject,
            isResized: Boolean,
        ): JsonObject? {
            val strokes: List<IconStroke> = iconStrokes(objects, layer)
            val own: List<Double> = strokes.map { it.width }
            val mains: List<Double> = iconStrokes(allObjects, main).map { it.width }
            fun of(objects: JsonObject, shape: JsonObject): JsonObject? {
                val component: JsonObject? = components[shape.string("componentId")]
                val drawing: JsonObject? = component?.string("mainInstanceId")?.let(allObjects::get)
                return iconStroke(objects, shape, drawing)
            }
            if (isResized) {
                // The code scales its stroke with its size, unless one of them has its own
                val stroke: JsonObject? = of(objects, layer)
                val isScaled: Boolean = stroke == null
                if (isScaled && of(JsonObject(allObjects), main) == null) return null
                return JsonObject(
                    mapOf(
                        "width" to JsonPrimitive(own.maxOrNull() ?: return null),
                        "mainWidth" to JsonPrimitive(mains.maxOrNull() ?: return null),
                    ) +
                        if (stroke == null) mapOf("scaled" to JsonPrimitive(true))
                        else stroke.filterKeys { it == "token" }
                )
            }
            // A filled icon instead of one with strokes is the caller's, as any icon
            val width: Double = own.maxOrNull() ?: return null
            val mainWidth: Double = mains.maxOrNull() ?: return null
            if (abs(width - mainWidth) <= StrokeTolerance) return null
            val token: String? = strokes.map { it.token }.distinct().singleOrNull()
            return JsonObject(
                mapOf("width" to JsonPrimitive(width), "mainWidth" to JsonPrimitive(mainWidth)) +
                    listOfNotNull(token?.let { "token" to JsonPrimitive(it) })
            )
        }

        /**
         * The layers inside the [copy] of a component that don't have the style of its main, by the
         * name of the layer in the component: their `color` if it is another one, a token or a
         * value without one, the other style groups that they override, as `touched`, and their
         * `size` if it is fixed at another one, or the `stroke` of an icon. If the color of a text
         * or an icon is another one, all of them are here, without `color` the ones that keep
         * theirs. The copies inside of the copy and the items of its lists are not read, as they
         * are the caller's, except the layers that they hide, `hidden`, as their component draws
         * them. The `overrides` of a layer are the values of its corners and its padding if it
         * overrides them, as a component can take them as parameters, and the ones of its corners
         * if it has the corners of the root in its component and the copy gives the root others, so
         * the generator knows whether it follows the root.
         */
        private fun layerOverrides(objects: JsonObject, copy: JsonObject): List<JsonObject> {
            val layers: MutableList<JsonObject> = mutableListOf()
            val mainRoot: JsonObject? = copy.string("shapeRef")?.let(allObjects::get)
            fun radius(shape: JsonObject): Pair<JsonElement?, JsonObject> =
                style(RadiusGroup, shape) to groupTokens(RadiusGroup, shape)
            val rootRadius: Pair<JsonElement?, JsonObject>? = mainRoot?.let(::radius)
            val changesRootRadius: Boolean = rootRadius != null && radius(copy) != rootRadius
            /**
             * [nested] is the component of the copy inside of the [copy] that has the layer, and
             * [isContent] says if it is in a list or a slot, where only the copies are drawn by
             * their component.
             */
            fun walk(id: String, nested: String?, isContent: Boolean = false) {
                val layer: JsonObject = objects[id] as? JsonObject ?: return
                // A swapped icon has another main, and the mark of the layer that it replaces
                val swapped: String? =
                    layer.strings("touched").firstNotNullOfOrNull {
                        it.removePrefix(SwapSlot).takeIf { slot -> slot != it }
                    }
                val main: JsonObject =
                    (swapped ?: layer.string("shapeRef"))?.let(allObjects::get) ?: return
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
                val isMarked: Boolean = ContentMarks.any(name.trim()::endsWith)
                if (kind == null && (isContent || isMarked)) {
                    children.forEach { walk(it, nested, isContent = true) }
                    return
                }
                if (kind == PenpotComponentKind.Component || (kind == null && nested != null)) {
                    val component: String? =
                        if (componentId == null) nested
                        else components[componentId]?.let(::fullName) ?: componentId
                    children.forEach { walk(it, component) }
                    return
                }
                if (nested != null || isContent || isMarked) return
                val isIcon: Boolean = kind == PenpotComponentKind.Icon
                // A drawing or a group in place has its own rules, in the component
                if (kind == null && layer.string("type") !in LayerTypes) return
                if (kind == PenpotComponentKind.Image) {
                    val isResized: Boolean = resized(layer, main)
                    val changesRadius: Boolean = !sameLayerStyle(RadiusGroup, layer, main)
                    val keepsRootRadius: Boolean =
                        changesRootRadius && !changesRadius && radius(main) == rootRadius
                    val glow: String = PenpotLayerStyle.Glow.group
                    val changesGlow: Boolean =
                        PenpotPictureGlow.isMarked(main.string("name")) &&
                            !sameLayerStyle(glow, layer, main)
                    val changed: List<String> =
                        listOfNotNull(
                            RadiusGroup.takeIf { changesRadius },
                            glow.takeIf { changesGlow },
                        )
                    val corners: JsonObject? =
                        overrides(
                            layer,
                            changed + listOfNotNull(RadiusGroup.takeIf { keepsRootRadius }),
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
                            main =
                                colors(allObjects, main) to
                                    colors(allObjects, main, byToken = false),
                        )
                    } else {
                        colorOverride(
                            own = fillColors(layer, byToken = true) to fillColors(layer),
                            main = fillColors(main, byToken = true) to fillColors(main),
                        )
                    }
                val touched: List<String> =
                    if (isIcon) emptyList()
                    else layerStyleGroups(layer).filterNot { sameLayerStyle(it, layer, main) }
                val isResized: Boolean = resized(layer, main)
                val stroke: JsonObject? =
                    if (isIcon) strokeOverride(objects, layer, main, isResized) else null
                val type: String = if (isIcon) "icon" else layer.string("type").orEmpty()
                val followsRoot: Boolean =
                    !isIcon &&
                        changesRootRadius &&
                        RadiusGroup !in touched &&
                        radius(main) == rootRadius &&
                        radius(main).second.isNotEmpty()
                val overrides: JsonObject? =
                    overrides(
                        layer,
                        touched + listOfNotNull(RadiusGroup.takeIf { followsRoot }),
                        isResized,
                    )
                if (
                    color != null ||
                        touched.isNotEmpty() ||
                        overrides != null ||
                        isResized ||
                        type in ContentTypes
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
                "color" in it && it.string("type") in ContentTypes
            }
            return layers.filter { layer ->
                recolors ||
                    listOf("color", "touched", "overrides", "size", "stroke", "hidden", "shown")
                        .any {
                            it in layer
                        }
            }
        }

        /**
         * A copy of an image inside a copy, as the photo of a thumbnail, that has another size than
         * in its component, with its `size`, the one in the component, and if it `covers` its
         * board, as a photo that a cover stretches to its size: it is as large as the board, or
         * larger if the board clips it.
         */
        private fun resizedPicture(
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
                        own >= size - LayerSizeTolerance &&
                            (isClipped || own <= size + LayerSizeTolerance)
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

        private fun size(shape: JsonObject): JsonObject =
            JsonObject(
                listOf("width", "height")
                    .mapNotNull { key -> shape[key]?.let { key to it } }
                    .toMap()
            )

        /**
         * The size that [main] has in the place of a [layer] of a copy: the one of the layer along
         * the axis that it only fills, hugs or is stretched along.
         */
        private fun sizeIn(layer: JsonObject, main: JsonObject): JsonObject {
            val axes: Set<String> = resizedAxes(layer, main)
            return JsonObject(size(layer) + size(main).filterKeys { it in axes })
        }

        /**
         * The `color` of a layer of a copy that isn't the one of its [main], by tokens and by
         * values, with the token of the main as `mainColor`; null if it inherits it: a layer
         * without the token of its main has its color.
         */
        private fun colorOverride(
            own: Pair<List<String>, List<String>>,
            main: Pair<List<String>, List<String>>,
        ): JsonObject? {
            val (tokens: List<String>, values: List<String>) = own
            val color: String = tokens.distinct().singleOrNull() ?: return null
            val mainColor: String? = main.first.distinct().singleOrNull()
            val inherits: Boolean =
                color == mainColor || (color.startsWith("#") && values == main.second)
            if (inherits) return null
            return JsonObject(
                buildMap {
                    put("color", JsonPrimitive(color))
                    mainColor?.let { put("mainColor", JsonPrimitive(it)) }
                }
            )
        }

        /**
         * The values of the [touched] style groups of the copy [shape] that a component takes as
         * parameters, its fills, strokes, corners, shadows, gap and padding, with their tokens;
         * null if it touches none of them.
         */
        private fun overrides(
            shape: JsonObject,
            touched: List<String>,
            isResized: Boolean = false,
        ): JsonObject? {
            val groups: List<String> = touched.filter { it in OverridableGroups }
            val tokens: JsonObject? = shape["appliedTokens"] as? JsonObject
            val others: List<String> =
                listOf("width", "height").filter { isResized } +
                    listOf("typography").filter { TextStyleGroup in touched }
            val otherTokens: Map<String, JsonElement> = tokens.orEmpty().filterKeys { it in others }
            if (groups.isEmpty() && otherTokens.isEmpty()) return null
            val out: MutableMap<String, JsonElement> = mutableMapOf()
            out["name"] = JsonPrimitive(shape.string("name").orEmpty())
            out["type"] = JsonPrimitive(shape.string("type").orEmpty())
            val overriddenTokens: MutableMap<String, JsonElement> = otherTokens.toMutableMap()
            groups.forEach { group ->
                when (group) {
                    "fill-group" -> out["fills"] = JsonArray(shape.objects("fills").map(::fill))
                    "stroke-group" ->
                        out["strokes"] = JsonArray(shape.objects("strokes").map(::stroke))
                    "radius-group" ->
                        listOf("r1", "r2", "r3", "r4").forEach { key ->
                            shape[key]?.let { out[key] = it }
                        }
                    "shadow-group" ->
                        out["shadows"] =
                            JsonArray(
                                shape
                                    .objects("shadow")
                                    .filter { it.boolean("hidden") != true }
                                    .map(::shadow)
                            )
                    "layout-gap" -> {
                        out["layout"] = JsonPrimitive("flex")
                        shape["layoutGap"]?.let { out["layoutGap"] = it }
                    }
                    "layout-padding" -> {
                        out["layout"] = JsonPrimitive("flex")
                        shape["layoutPadding"]?.let { out["layoutPadding"] = it }
                    }
                }
                if (group != "shadow-group" || !hidesShadow(shape)) {
                    overriddenTokens += groupTokens(group, shape)
                }
            }
            if (TextStyleGroup in touched) {
                (shape["content"] as? JsonObject)?.let {
                    out["textStyles"] = JsonArray(textStyles(it))
                }
            }
            if (overriddenTokens.isNotEmpty()) out["appliedTokens"] = JsonObject(overriddenTokens)
            return JsonObject(out)
        }

        /** The shadows of [shape] are hidden, so its shadow token isn't drawn in any theme. */
        private fun hidesShadow(shape: JsonObject): Boolean =
            shape.objects("shadow").let { shadows ->
                shadows.isNotEmpty() && shadows.all { it.boolean("hidden") == true }
            }

        private fun fill(fill: JsonObject): JsonObject =
            JsonObject(
                buildMap {
                    val gradient: JsonObject? = fill["fillColorGradient"] as? JsonObject
                    when {
                        fill.containsKey("fillImage") -> put("image", JsonPrimitive(true))
                        gradient != null -> put("gradient", gradient(gradient))
                        else -> fill["fillColor"]?.let { put("color", it) }
                    }
                    fill["fillOpacity"]?.let { put("opacity", it) }
                }
            )

        /** A gradient: its type, its ends as fractions of the shape, and its color stops. */
        private fun gradient(gradient: JsonObject): JsonObject =
            JsonObject(
                buildMap {
                    GradientKeys.forEach { key -> gradient[key]?.let { put(key, it) } }
                    put(
                        "stops",
                        JsonArray(
                            gradient.objects("stops").map { stop ->
                                JsonObject(
                                    listOf("color", "offset", "opacity")
                                        .mapNotNull { key -> stop[key]?.let { key to it } }
                                        .toMap()
                                )
                            }
                        ),
                    )
                }
            )

        /** A shadow layer: its style, offset, blur, spread, color and opacity. */
        private fun shadow(shadow: JsonObject): JsonObject =
            JsonObject(
                buildMap {
                    listOf("style", "offsetX", "offsetY", "blur", "spread").forEach { key ->
                        shadow[key]?.let { put(key, it) }
                    }
                    (shadow["color"] as? JsonObject)?.let { color ->
                        color["color"]?.let { put("color", it) }
                        color["opacity"]?.let { put("opacity", it) }
                    }
                }
            )

        private fun stroke(stroke: JsonObject): JsonObject =
            JsonObject(
                buildMap {
                    stroke["strokeColor"]?.let { put("color", it) }
                    if (stroke.containsKey("strokeColorGradient")) {
                        put("gradient", JsonPrimitive(true))
                    }
                    stroke["strokeOpacity"]?.let { put("opacity", it) }
                    stroke["strokeWidth"]?.let { put("width", it) }
                    PenpotSideBorder.of(stroke)?.let { put(PenpotSideBorder.Key, it) }
                    stroke["strokeAlignment"]?.let { put("alignment", it) }
                    stroke["strokeStyle"]?.let { put("style", it) }
                }
            )

        /**
         * The color token of each fill and stroke of [shape], or its value without one or if it is
         * not [byToken].
         */
        private fun colors(
            objects: Map<String, JsonElement>,
            shape: JsonObject,
            byToken: Boolean = true,
        ): List<String> {
            if (shape.boolean("hidden") == true) return emptyList()
            val tokens: JsonObject? = (shape["appliedTokens"] as? JsonObject)?.takeIf { byToken }
            val fills: List<String> =
                shape.objects("fills").mapNotNull { fill ->
                    tokens?.string("fill") ?: fill.string("fillColor")?.lowercase()
                }
            val strokes: List<String> =
                shape.objects("strokes").mapNotNull { stroke ->
                    tokens?.string("strokeColor") ?: stroke.string("strokeColor")?.lowercase()
                }
            return fills +
                strokes +
                shape.strings("shapes").flatMap { id ->
                    (objects[id] as? JsonObject)?.let { colors(objects, it, byToken) }.orEmpty()
                }
        }
    }

    /**
     * The styles that a [layer] of a copy doesn't have as its [main], its layer in the component:
     * its color, its other style groups, as `radius-group`, its opacity, its blur, and its size,
     * the one of its [slot] if it is a copy swapped for another one. The value counts, not what
     * Penpot marks as changed, which it does also with the value of the main.
     */
    fun changedStyles(
        layer: JsonObject,
        main: JsonObject,
        slot: JsonObject = main,
    ): List<String> {
        if (layer.string("type") !in LayerTypes) return emptyList()
        val own: String? = fillColors(layer, byToken = true).distinct().singleOrNull()
        val inherited: String? = fillColors(main, byToken = true).distinct().singleOrNull()
        val hasColor: Boolean =
            own == inherited ||
                (own?.startsWith("#") != false && fillColors(layer) == fillColors(main))
        val hasPhoto: Boolean =
            listOf(layer, main).any { shape ->
                shape.objects("fills").any { it.containsKey("fillImage") }
            }
        return listOfNotNull("fill-group".takeUnless { hasColor || hasPhoto }) +
            layerStyleGroups(layer).filterNot { sameLayerStyle(it, layer, main) } +
            PenpotLayerEffects.changes(layer, main) +
            listOfNotNull(
                SizeGroup.takeIf { resized(layer, slot) || leastSizes(layer, slot).isNotEmpty() }
            )
    }

    /** The color of the fill of a layer or of a text: its token, or its value without one. */
    private fun fillColors(shape: JsonObject, byToken: Boolean = false): List<String> {
        val token: String? = (shape["appliedTokens"] as? JsonObject)?.string("fill")
        if (byToken && token != null) return listOf(token)
        val content: JsonObject? = shape["content"] as? JsonObject
        return if (content != null) {
            textStyles(content).mapNotNull { it.string("fill")?.lowercase() }.distinct()
        } else {
            shape.objects("fills").mapNotNull { it.string("fillColor")?.lowercase() }
        }
    }

    /** The style groups of a [layer] of a copy, besides its color, size and visibility. */
    private fun layerStyleGroups(layer: JsonObject): List<String> =
        if (layer.string("type") == "text") listOf(TextStyleGroup)
        else OverridableTokens.keys.filter { it != "fill-group" }

    /**
     * Whether a layer of a copy has the style [group] of its [main], and its token. The value of a
     * color or a shadow with the same token is the one of the theme that each file shows.
     */
    private fun sameLayerStyle(group: String, layer: JsonObject, main: JsonObject): Boolean {
        val keys: List<String> = OverridableTokens[group] ?: listOf("typography")
        val tokens: JsonObject? = layer["appliedTokens"] as? JsonObject
        val mainTokens: JsonObject? = main["appliedTokens"] as? JsonObject
        fun hasToken(key: String): Boolean =
            tokens?.string(key).let { it != null && it == mainTokens?.string(key) }
        if (group == "shadow-group" && hasToken("shadow")) return true
        // The color of the glow of a picture is the one of the picture, which a copy can swap
        val isGlow: Boolean =
            group == "shadow-group" && PenpotPictureGlow.isMarked(main.string("name"))
        fun JsonObject.withoutColor(): JsonElement? =
            when {
                isGlow ->
                    JsonArray(
                            objects("shadow").map { shadow ->
                                val opacity: JsonElement? =
                                    (shadow["color"] as? JsonObject)?.get("opacity")
                                JsonObject(
                                    shadow.filterKeys { it != "id" && it != "color" } +
                                        ("opacity" to (opacity ?: JsonNull))
                                )
                            }
                        )
                        .sorted()
                group == TextStyleGroup ->
                    JsonArray(
                        (this["content"] as? JsonObject)?.let(::textStyles).orEmpty().map {
                            JsonObject(it.filterKeys { key -> key != "fill" })
                        }
                    )
                group == "stroke-group" && hasToken("strokeColor") ->
                    style(
                        group,
                        JsonObject(
                            this +
                                ("strokes" to
                                    JsonArray(
                                        objects("strokes").map { stroke ->
                                            JsonObject(stroke.filterKeys { it !in StrokeColorKeys })
                                        }
                                    ))
                        ),
                    )
                else -> style(group, this)
            }
        return layer.withoutColor() == main.withoutColor() &&
            keys.none { key ->
                val token: String? = tokens?.string(key)
                val mainToken: String? = mainTokens?.string(key)
                token != null && mainToken != null && token != mainToken
            }
    }

    private fun resized(layer: JsonObject, main: JsonObject): Boolean =
        resizedAxes(layer, main).isNotEmpty()

    /**
     * The `width` and the `height` that a [layer] of a copy fixes at another size than in its
     * [main]: the size of one that fills or hugs, or that is stretched by its constraints, follows
     * the copy. The size of a layer named `fill` is the progress of its track, and the one of a
     * text, its lines. Another token with the size of the main draws the same, and so does the
     * least size of a main that hugs.
     */
    private fun resizedAxes(layer: JsonObject, main: JsonObject): Set<String> {
        if (layer.string("type") == "text") return emptySet()
        if (main.string("name").orEmpty().trim().equals("fill", ignoreCase = true)) {
            return emptySet()
        }
        fun resized(size: String, sizing: String, constraint: String): Boolean {
            if ((layer.string(sizing) ?: "fix") != "fix") return false
            if (layer.string(constraint) in StretchConstraints) return false
            val token: String? = (layer["appliedTokens"] as? JsonObject)?.string(size)
            val mainTokens: JsonObject? = main["appliedTokens"] as? JsonObject
            val least: String? = mainTokens?.string("layoutItemMin${size.first().uppercase()}")
            val isHug: Boolean = main.string(sizing) == "auto"
            if (token != null && (token == mainTokens?.string(size) || isHug && token == least)) {
                return false
            }
            val own: Double = layer.double(size) ?: return false
            val value: Double = main.double(size) ?: return false
            return abs(own - value) > LayerSizeTolerance
        }
        return setOfNotNull(
            "width".takeIf { resized(it, "layoutItemHSizing", "constraintsH") },
            "height".takeIf { resized(it, "layoutItemVSizing", "constraintsV") },
        )
    }

    /**
     * The least sizes of [main], by key, that a [layer] of a copy that hugs its content changes for
     * its own, 0 for none.
     */
    private fun leastSizes(layer: JsonObject, main: JsonObject): Map<String, Double> =
        mapOf("layoutItemMinW" to "layoutItemHSizing", "layoutItemMinH" to "layoutItemVSizing")
            .filter { (least, sizing) ->
                val own: Double = layer.double(least) ?: 0.0
                layer.string(sizing) == "auto" &&
                    main.string(sizing) == "auto" &&
                    abs(own - (main.double(least) ?: 0.0)) > LayerSizeTolerance
            }
            .mapValues { (least) -> main.double(least) ?: 0.0 }

    /** The size of [main], and its least ones that a [layer] of a copy changes. */
    fun mainSize(layer: JsonObject, main: JsonObject): JsonObject =
        JsonObject(
            main.filterKeys { it == "width" || it == "height" } +
                leastSizes(layer, main).mapValues { JsonPrimitive(it.value) }
        )

    /** The tokens of [shape] for the style [group], by property. */
    private fun groupTokens(group: String, shape: JsonObject): JsonObject {
        val keys: List<String> = OverridableTokens[group].orEmpty()
        val tokens: JsonObject? = shape["appliedTokens"] as? JsonObject
        return JsonObject(tokens.orEmpty().filterKeys { it in keys })
    }

    /**
     * Whether the copy [shape] has the style [group] of its [main] shape, by value: a copy without
     * the token of its main, or with a token of the same value, inherits it. False for the groups
     * that are not compared.
     */
    private fun sameStyle(group: String, shape: JsonObject, main: JsonObject): Boolean {
        val copyStyle: JsonElement = style(group, shape) ?: return false
        return copyStyle == style(group, main)
    }

    /** The values of a style group of [shape], or null if it is not compared. */
    private fun style(group: String, shape: JsonObject): JsonElement? {
        fun values(vararg keys: String): Map<String, JsonElement> = keys.associateWith { key ->
            shape[key] ?: JsonNull
        }
        val values: Map<String, JsonElement> =
            when (group) {
                "fill-group" -> mapOf("fills" to JsonArray(shape.objects("fills")))
                "stroke-group" ->
                    mapOf("strokes" to JsonArray(shape.objects("strokes").map(::uniformStroke)))
                "radius-group" ->
                    listOf("r1", "r2", "r3", "r4").associateWith {
                        JsonPrimitive(shape.double(it) ?: 0.0)
                    }
                "shadow-group" -> mapOf("shadow" to JsonArray(shape.objects("shadow")))
                "layout-gap" -> values("layoutGap")
                "layout-padding" -> values("layoutPadding")
                "visibility-group" ->
                    mapOf("hidden" to JsonPrimitive(shape.boolean("hidden") == true))
                "text-font-group",
                "text-content-attribute" ->
                    mapOf(
                        "styles" to
                            JsonArray(
                                (shape["content"] as? JsonObject)?.let(::textStyles).orEmpty()
                            )
                    )
                else -> return null
            }
        return JsonObject(values).withoutIds().sorted()
    }

    /** A stroke without the width of each side when they are its width. */
    private fun uniformStroke(stroke: JsonObject): JsonObject {
        val width: JsonElement? = stroke["strokeWidth"]
        val sides: List<JsonElement?> = StrokeWidthSides.map { stroke[it] }
        val uniform: Boolean = sides.all { it == null || it.sorted() == width?.sorted() }
        return if (uniform) JsonObject(stroke.filterKeys { it !in StrokeWidthSides }) else stroke
    }

    /**
     * The distinct styles of the text spans, as a text with one style has one, from the one of most
     * of the text. The alignment is the one of their paragraph, the one that Penpot draws: a span
     * can keep an old one.
     */
    private fun textStyles(content: JsonObject): List<JsonObject> {
        val styles: MutableList<Pair<JsonObject, Int>> = mutableListOf()
        fun walk(node: JsonObject, inherited: Map<String, JsonElement>) {
            val text: String? = node.string("text")
            val keys: List<String> =
                if (text == null) TextStyleKeys else TextStyleKeys - ParagraphStyleKey
            val own: Map<String, JsonElement> =
                inherited + keys.mapNotNull { key -> node[key]?.let { key to it } }
            if (text != null) {
                if (text.isNotEmpty()) {
                    // Penpot leaves the default font style out until a text is retyped
                    val styled: Map<String, JsonElement> =
                        if (own["fontStyle"].let { it != null && it !is JsonNull }) own
                        else own + ("fontStyle" to JsonPrimitive("normal"))
                    val fill: JsonElement? = node.objects("fills").firstOrNull()?.get("fillColor")
                    val style: Map<String, JsonElement> =
                        if (fill != null) styled + ("fill" to fill) else styled
                    styles += JsonObject(style).sorted().asObject("a text style") to text.length
                }
                return
            }
            node.objects("children").forEach { walk(it, own) }
        }
        walk(content, emptyMap())
        return styles
            .groupBy({ (style, _) -> style }, { (_, length) -> length })
            .entries
            .sortedByDescending { (_, lengths) -> lengths.sum() }
            .map { it.key }
    }

    /** The text style that Penpot reads from the paragraph, and not from its spans. */
    private const val ParagraphStyleKey: String = "textAlign"

    /** The layouts that place the layers of a board. */
    private val Layouts: Set<String> = setOf("flex", "grid")

    private val StrokeWidthSides: List<String> =
        listOf("strokeWidthTop", "strokeWidthRight", "strokeWidthBottom", "strokeWidthLeft")

    /** The keys of a Penpot gradient that are kept, besides its stops. */
    private val GradientKeys: List<String> =
        listOf("type", "startX", "startY", "endX", "endY", "width")

    /**
     * The tokens of each style group that a copy can override, as the component takes them as
     * parameters: its container color, border, shape, shadows, spacing and content padding.
     */
    val OverridableTokens: Map<String, List<String>> =
        mapOf(
            "fill-group" to listOf("fill"),
            "stroke-group" to listOf("strokeColor", "strokeWidth") + StrokeWidthSides,
            "radius-group" to listOf("r1", "r2", "r3", "r4"),
            "shadow-group" to listOf("shadow"),
            "layout-gap" to listOf("rowGap", "columnGap"),
            "layout-padding" to listOf("p1", "p2", "p3", "p4"),
        )

    /** The keys of a stroke that a color token gives. */
    private val StrokeColorKeys: Set<String> = setOf("strokeColor", "strokeOpacity")

    private val OverridableGroups: Set<String> = OverridableTokens.keys

    /** The style group of the corners. */
    private const val RadiusGroup: String = "radius-group"

    /** The size of a layer among its styles. */
    const val SizeGroup: String = "size"

    /** The style group of the font of a text. */
    const val TextStyleGroup: String = "text-font-group"

    /** The end of the name of a layer whose content is the caller's: a list or a slot. */
    private val ContentMarks: List<String> = listOf("[]", "()")

    /** The types of the layers with the content color of a component. */
    private val ContentTypes: Set<String> = setOf("text", "icon")

    /** The types of the layers of a component whose style a copy can override. */
    private val LayerTypes: Set<String> = setOf("text", "frame", "rect", "circle")

    private val StretchConstraints: Set<String> = setOf("leftright", "topbottom", "scale")

    private const val SwapSlot: String = "swap-slot-"

    /** How much a layer of a copy can differ from its size in the component, as a copy does. */
    private const val LayerSizeTolerance: Double = 0.5

    /** The states of the cells of a code without a character. */
    private val EmptyCellStates: List<String> = listOf("active", "empty")

    /** How much the stroke of an icon can differ from a scaled one, as 1.33 from 2 × 16 / 24. */
    private const val StrokeTolerance: Double = 0.02

    /** Without the ids of the fills, strokes and shadows, which a copy can have new ones. */
    private fun JsonElement.withoutIds(): JsonElement =
        when (this) {
            is JsonObject ->
                JsonObject(filterKeys { it != "id" }.mapValues { it.value.withoutIds() })
            is JsonArray -> JsonArray(map { it.withoutIds() })
            is JsonPrimitive -> this
        }

    @OptIn(ExperimentalSerializationApi::class)
    fun print(element: JsonElement): String {
        val printer = Json {
            prettyPrint = true
            prettyPrintIndent = "  "
        }
        return printer.encodeToString(JsonElement.serializer(), element) + "\n"
    }

    /** Sorted keys, and numbers rounded to two decimals, as Penpot keeps float noise. */
    private fun JsonElement.sorted(decimals: Int = 2): JsonElement =
        when (this) {
            is JsonObject ->
                JsonObject(
                    entries.sortedBy { it.key }.associate { it.key to it.value.sorted(decimals) }
                )
            is JsonArray -> JsonArray(map { it.sorted(decimals) })
            is JsonPrimitive -> rounded(decimals)
        }

    private fun JsonPrimitive.rounded(decimals: Int): JsonPrimitive {
        if (isString) return this
        val long: Long? = longOrNull
        if (long != null) return this
        val double: Double = doubleOrNull ?: return this
        val scale: Double = 10.0.pow(decimals)
        val value: Double = round(double * scale) / scale
        return if (value % 1.0 == 0.0) JsonPrimitive(value.toLong()) else JsonPrimitive(value)
    }
}
