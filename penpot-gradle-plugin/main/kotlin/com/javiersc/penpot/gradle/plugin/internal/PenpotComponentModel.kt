package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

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
internal val StateKeys: Set<String> =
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

internal fun JsonObject.boolean(key: String): Boolean? = (get(key) as? JsonPrimitive)?.booleanOrNull

internal fun JsonObject.numbers(key: String): Map<String, Double> =
    (get(key) as? JsonObject)
        ?.mapNotNull { (name, value) ->
            (value as? JsonPrimitive)?.doubleOrNull?.let { name to it }
        }
        ?.toMap() ?: emptyMap()
