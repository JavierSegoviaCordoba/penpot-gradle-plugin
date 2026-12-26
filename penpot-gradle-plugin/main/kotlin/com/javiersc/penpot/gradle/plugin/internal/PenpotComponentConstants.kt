package com.javiersc.penpot.gradle.plugin.internal

internal const val TypeParameter: String = "%T"

/** The parameter with the effects of a click, its indication. */
internal const val ClickEffectsName: String = "effects"

/** The color of the content of a clicked layer without texts nor icons. */
internal const val OnSurface: String = "color.on-surface"

/** A clicked layer without texts is an icon if it is at most this wide for its height. */
internal const val IconRatio: Double = 1.25

/** The longest side of a layer that is only an icon, whose click is a circle. */
internal const val IconSize: Double = 56.0

/** The least space above and below the content of a row that ends at the lines of a list. */
internal const val ListedPadding: Double = 12.0

/** The most height of a line between the rows of a list. */
internal const val LineSize: Double = 2.0

/** The names of the properties whose values are states of the same layer. */
internal val StateProperties: Set<String> =
    setOf("state", "selected", "active", "checked", "current", "enabled", "disabled")

/** The values that are states of the same layer, in a property with any name. */
internal val StateValues: Set<String> =
    setOf(
        "selected",
        "unselected",
        "active",
        "inactive",
        "checked",
        "unchecked",
        "disabled",
    )

/** The padding of a layer without a background that already has space for its effects. */
internal const val ClickPadding: Double = 8.0

/** The style parameter of the color of the texts and the icons. */
internal const val ContentColor: String = "contentColor"

/** The type of the colors that a slot takes, and one that the design doesn't give. */
internal const val ColorType: String = "Color"

/** The type of the modifier of each item of a list that is a row. */
/** The start of a lambda, as `{ Modifier }`, which isn't `{ effects -> … }`. */
internal val LambdaWithoutParameters: Regex = Regex("""^\{(?!\s*\w+(, \w+)* ->)""")

internal const val ItemModifierType: String = "@Composable RowScope.(index: Int) -> Modifier"

/** Between the name of a board and the one of a layer inside it. */
internal const val PathSeparator: String = " › "

/** What a copy of a component is, as a parameter. */
internal const val ContentKind: String = "content"

/** What a layer is, the first one with the name of the layer as its parameter. */
internal val LayerKinds: List<String> = listOf(ContentKind, "text", "icon", "image")

internal const val UnspecifiedColor: String = "Color.Unspecified"

internal const val UnspecifiedDp: String = "Dp.Unspecified"

/** How many values of a parameter the documentation of an item says, and how long. */
internal const val MaxItemValues: Int = 2

internal const val MaxItemValueLength: Int = 100

/** The style parameter of the color of a layer, as `iconColor` for `icon`. */
internal fun layerColorName(layer: String): String = "$layer color".toCamelName()

/** The style parameter of the padding of a layer, as `glowOverlayPadding`. */
internal fun layerPaddingName(layer: String): String = "$layer padding".toCamelName()

/** The modifiers that give a layer its size. */
internal val SizeFunctions: Set<String> = setOf("size", "width", "height")

/** The modifiers that give its width to a layer, besides a weight in a row. */
internal val WidthFunctions: Set<String> = setOf("size", "width", "fillMaxWidth")

/** The modifiers of a layer in its parent that don't give it a size. */
internal val PositionFunctions: Set<String> =
    setOf("align", "padding", "outset", "wrapContentWidth", "wrapContentHeight", "spin")

/**
 * The least contrast with the surface of the fill of a button that rises: a tint of a chip has
 * less, and the lightest color of a main button, as a yellow, has more.
 */
internal const val FilledContrast: Double = 1.3

/** The end of the name of a layer that is a slot, as `value()`. */
internal const val SlotMark: String = "()"

/** The name of the fill of a progress track, and of the fraction of its width. */
internal const val ProgressFillName: String = "fill"

internal const val ProgressName: String = "progress"

/** The name of the fraction of the height of a track that its fill fills. */
internal const val FractionName: String = "fraction"

/** The name of the gradient brush, after the name of the composable of its file. */
internal const val FractionGradientClass: String = "FractionGradient"

/** The vector layers, which are icons when they are a component. */
internal val Vectors: Set<String> = setOf("path", "svg-raw", "bool")

/** The layers that can hold the vectors of an icon drawn in place. */
internal val DrawingContainers: Set<String> = setOf("group", "frame", "rect", "circle")

/** The words that name an icon drawn in place, as `google mark`. */
internal val IconNames: Set<String> = setOf("icon", "logo", "mark")

internal val NonLetters: Regex = Regex("[^a-z]+")

/** The number at the end of a layer name, as in `cell 2`. */
internal val TrailingNumber: Regex = Regex("[\\s_-]*\\d+$")

/** The error of a number of the components file, which has two decimals. */
internal const val RoundingError: Double = 0.005

/** The center of a board, in the text of a problem. */
internal const val BoardCenter: String = "center"

/** The error of a position, a difference of two rounded numbers: no distance. */
internal const val EdgeTolerance: Double = 0.02

/** How far from the center Penpot leaves a centered layer, as it snaps it to the pixel. */
internal const val CenterTolerance: Double = 0.5

/** How much a copy can differ from the size of its component, as Penpot rounds sizes. */
internal const val SizeTolerance: Double = 0.5

/** The longest arguments that a call without modifier keeps in one line. */
internal const val InlineLength: Int = 60

/** The most lines of the body of a composable whose calls are all in it. */
internal const val MaxBodyLines: Int = 1_000

internal const val SplitFunction: String = "Variant"

/** The arguments before `modifier`: what the call shows, as a text or an image. */
internal val LeadingArguments: Set<String> =
    setOf("text", "painter", "imageVector", "contentDescription", "value", "onValueChange")

/** The layers that are boards, which have a fill, strokes and corners. */
internal val BoardTypes: Set<String> = setOf("frame", "rect", "circle")

/** The style groups of a root that a copy can override, as they are its parameters. */
internal val RootStyleGroups: Set<String> =
    setOf(
        "fill-group",
        "stroke-group",
        "radius-group",
        "shadow-group",
        "layout-gap",
        "layout-padding",
    )

/** The justifications of a flex layout that space its layers by its gap. */
internal val SpacedJustifications: Set<String> = setOf("start", "center", "end")

/** With more variants, a value of each one is a `when` of each property. */
internal const val MostListedVariants: Int = 8

/** The largest font scale of Android's settings. */
internal const val LargestFontScale: Double = 2.0

/** The layer of a password that shows its text, and the parameter that says if it does. */
internal const val VisibilityLayer: String = "toggle visibility"

internal const val IsTextVisible: String = "isTextVisible"

/** The blur of a layer and all it draws, the only one that Compose draws. */
internal const val LayerBlur: String = "layer-blur"

/** Compose's blur: σ = [BlurSigmaScale] × radius + [BlurSigmaOffset]. */
internal const val BlurSigmaScale: Double = 0.57735

internal const val BlurSigmaOffset: Double = 0.5

internal val PaddingKeys: List<String> = listOf("p1", "p2", "p3", "p4")

internal val MarginKeys: List<String> = listOf("m1", "m2", "m3", "m4")

/** The style overrides a copy can't have, as its component is a slot. */
internal val StyleOverrides: Set<String> =
    setOf(
        "fill-group",
        "layout-gap",
        "layout-padding",
        "radius-group",
        "shadow-group",
        "stroke-group",
        "text-content-attribute",
        "text-font-group",
        "visibility-group",
    )

/** The names Penpot gives new layers, as `Text`, `Rectangle 2` or `Board`. */
internal val GenericName: Regex =
    Regex(
        "^(text|rectangle|ellipse|board|frame|group|path|vector|line|curve|bool|" +
            "component|layer|copy of .*|.* copy)( \\d+)?$|^\\d*$",
        RegexOption.IGNORE_CASE,
    )
