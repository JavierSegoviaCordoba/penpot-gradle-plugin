package com.javiersc.penpot.gradle.plugin.internal

/**
 * How the theme paints a mask: with its [color], over its [background] and inside its [border],
 * which the [modifiers] of its board draw.
 */
internal class MaskPaint(
    val color: String,
    val background: String?,
    val border: String?,
    val modifiers: List<Call>,
) {
    /** The documentation of the image of the copy [shape]. */
    fun doc(shape: PenpotShape): String =
        "the image of `${shape.name}`, a mask, as `${shape.component}`: the theme " +
            "paints its opaque pixels with `$color`" +
            (background?.let { " over `$it`" } ?: "") +
            (border?.let { ", inside a border of `$it`" } ?: "") +
            ", so it gives only the shape, never the colors."
}

/** The [color] that a copy gives to a [layer], or to all the texts and icons without one. */
internal data class LayerColor(val layer: String?, val color: String)

/**
 * The style parameters of a component's root, as Compose components take them, with the design's
 * values as defaults: its [container] color (`Color`, or `Brush` with a gradient), the
 * [contentColor] of its texts and icons, its [border], the [shape] of its corners, its drop
 * [shadows] and [innerShadows], the [spacing] between its layers along its flex direction, by the
 * gap key `rowGap` or `columnGap`, and its [contentPadding]. A copy that overrides one of them
 * passes it. The [layerColors] are the layers inside it whose color a copy overrides, the
 * [shapeLayers] the ones with the corners of the root that a copy gives the corners of its root
 * too, so they take [shape], and the [paddingLayers] the boards whose padding a copy overrides.
 */
internal data class RootStyle(
    val container: String? = null,
    val contentColor: Boolean = false,
    val layerColors: List<String> = emptyList(),
    val border: Boolean = false,
    val shape: Boolean = false,
    val shadows: Boolean = false,
    val innerShadows: Boolean = false,
    val spacing: String? = null,
    val contentPadding: Boolean = false,
    val shapeLayers: List<String> = emptyList(),
    val paddingLayers: List<String> = emptyList(),
) {
    val containerName: String = if (container == "Brush") "containerBrush" else "containerColor"

    val params: List<StyleParam> =
        listOfNotNull(
            container?.let { StyleParam(containerName, it, "fill-group") },
            StyleParam(ContentColor, "Color", null).takeIf { contentColor },
        ) +
            layerColors.map { layer ->
                StyleParam(layerColorName(layer), "Color", null, layer = layer)
            } +
            listOfNotNull(
                StyleParam("border", "BorderStroke?", "stroke-group").takeIf { border },
                StyleParam("shape", "Shape", "radius-group").takeIf { shape },
                StyleParam("shadows", "List<Shadow>", "shadow-group").takeIf { shadows },
                StyleParam("innerShadows", "List<Shadow>", "shadow-group").takeIf {
                    innerShadows
                },
                StyleParam("spacing", "Dp", "layout-gap").takeIf { spacing != null },
                StyleParam("contentPadding", "PaddingValues", "layout-padding").takeIf {
                    contentPadding
                },
            ) +
            paddingLayers.map { layer ->
                StyleParam(layerPaddingName(layer), "PaddingValues", null, layer = layer)
            }
}

internal enum class Parent {
    Root,
    Row,
    Column,
    Box,
    /** The design's content of a slot, as `value()`: a lambda without the scope of a layout. */
    Slot,
}

/** An argument that a copy passes to its slot, as `null` for the `onClick` of a button. */
internal class SlotArgument(val name: String, val type: String, val value: String)

/** The values that all of [copies] have, the same in each one, with their imports. */
internal fun sameItemValues(copies: List<ItemCopy>): Map<String, PenpotCode> =
    copies
        .flatMap { it.values.keys }
        .distinct()
        .mapNotNull { name ->
            val value: PenpotCode = copies.first().values[name] ?: return@mapNotNull null
            if (copies.all { it.values[name]?.code == value.code }) name to value else null
        }
        .toMap()

/**
 * A copy of [component] that an item of a list draws, in its [layer], or the item itself if it is
 * null: the [values] that it gives to the parameters of its composable, null for one that the code
 * can't say, and the layers that it hides, as [hidden].
 */
internal class ItemCopy(
    val layer: String?,
    val component: String,
    val isIcon: Boolean,
    val values: Map<String, PenpotCode?>,
    val hidden: String,
)

/**
 * The [board] of the cells of a code, copies of [component], which have a variant of [enum] for
 * each state, [active], [empty] and [filled], and a text, [character]. The design puts [activeText]
 * in the active cell and [emptyText] in the empty ones.
 */
internal class CodeCells(
    val board: PenpotShape,
    val component: String,
    val enum: String,
    val property: String,
    val active: String,
    val empty: String,
    val filled: String,
    /** The state of a filled cell that is chosen, or null if the design doesn't draw it. */
    val selected: String?,
    val character: String,
    val activeText: String,
    val emptyText: String,
) {
    /**
     * The text of the active cell is its cursor: no character is in it yet, and an empty cell
     * doesn't have that text, as a `0` that both have to say that a digit goes there.
     */
    val hasCursor: Boolean = activeText.isNotEmpty() && activeText != emptyText
}

/** The style of a text, as `type.body.copy(color = …)`, and its [color]. */
internal data class TextStyleCall(val call: Call, val color: String)

/** How a text field takes the whole box that it is alone in: see `fieldBox`. */
internal class FieldBox(val size: List<Call>, val alignment: String, val textAlign: String?)

/** A text of the design, with its [style] and how it grows. */
internal class DrawnText(
    val shape: PenpotShape,
    val style: TextStyleCall,
    val lineArguments: List<Arg>,
    /** The parameters of its style that the copies change, as `labelTextStyle`. */
    val styles: Set<String>,
)

/**
 * An icon of the design, with its color, its [size], as `size(…)`, and its [stroke], or null if it
 * is the one that its size gives it.
 */
internal class DrawnIcon(
    val shape: PenpotShape,
    val color: String,
    val size: List<Call>,
    val stroke: String?,
    /** The parameters of its style that the copies change, as `iconStroke`. */
    val styles: Set<String>,
)

/**
 * Where a layer is along one axis of a board without layout, from its constraint: the [alignment]
 * of its edge, as `Start`, and what keeps it from being at it, the [distances] from it, or the
 * [constraint] that Penpot would name for where it is.
 */
internal class AxisPlacement(
    val alignment: String,
    val distances: List<Distance> = emptyList(),
    val constraint: String? = null,
)

/** The [side] that a layer goes out of its board by, as `bottom`, as its [padding] `p1`. */
internal class Outset(val side: String, val padding: String)

/** How a composable leaves out a layer that a copy of its component hides. */
internal sealed interface OptionalLayer {
    /** Its parameter is null, as the `icon` of a link. */
    data object Nullable : OptionalLayer

    /** It has no parameter, so it has a Boolean one, [parameter], as `showEventDot`. */
    data class Flag(val parameter: String) : OptionalLayer

    /** It is always there, as [reason] says. */
    data class Required(val reason: String) : OptionalLayer
}

/** How far a layer is [from] an edge, as `left`, or the center of its board. */
internal class Distance(val value: Double, val from: String)

/**
 * The [fill] of a progress track, which fills a fraction of the [available] size of the content of
 * the track along [horizontal]. [afterLayers] says if it is under other layers of its flow.
 */
internal class ProgressFill(
    val fill: PenpotShape,
    val horizontal: Boolean,
    val available: Double,
    val afterLayers: Boolean,
)

/** The [size] of the fill of a progress track along [horizontal]. */
internal class ProgressSize(val size: Call, val horizontal: Boolean)

/** The size of a layer along one axis. */
internal sealed interface Extent {
    /** Fill: `weight(1f)`, `fillMaxWidth()` or `fillMaxHeight()`. */
    data class Fill(val call: Call) : Extent

    /** A size token. */
    data class Token(val reference: String) : Extent

    /**
     * A size token that the texts inside can pass, as `heightIn(min = …)`: the design has room for
     * them, and with a larger font, or on more lines, they need more.
     */
    data class Minimum(val reference: String) : Extent

    /**
     * The width of its content, up to the one that the other layers of its row leave, as
     * `weight(1f, fill = false)`.
     */
    data object Shrink : Extent

    /**
     * The aspect ratio of a board with the proportion lock whose other axis fills, as
     * `aspectRatio(472f / 400f)`.
     */
    data class Ratio(val call: Call) : Extent

    /** The size that a copy gives to the layer, or the one of the design without it. */
    data class Copied(val call: Call) : Extent

    /** Hug, the size of the component of a copy, or the size the caller gives the root. */
    data object Content : Extent
}

/**
 * A color or a border of a layer of a field: its [base] value, and the ones that it has with the
 * [focused] and the [error] drawings, null if they are the same.
 */
internal class StateValue(
    val kind: Kind,
    val base: String,
    val focused: String?,
    val error: String?,
) {
    enum class Kind {
        Color,
        Border,
    }
}
