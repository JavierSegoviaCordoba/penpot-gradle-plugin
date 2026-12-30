package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonElement

/** The composable of one variant, and what keeps it from being generated. */
internal class PenpotVariantWriter(
    internal val writing: PenpotComponentWriter,
    val variant: PenpotVariant,
) {

    internal val generator: PenpotComponentGenerator
        get() = writing.generator

    val label: String = variant.label()
    val params: MutableList<Param> = mutableListOf()
    val problems: MutableList<Problem> = mutableListOf()

    /** The layers of the variant down to the one that is drawing, by name. */
    internal val layerNames: MutableList<String> = mutableListOf()
    var root: Call? = null

    /** The texts and the icons that are parameters, by parameter. */
    val drawnTexts: MutableMap<String, DrawnText> = mutableMapOf()
    val drawnIcons: MutableMap<String, DrawnIcon> = mutableMapOf()

    /** The design's value of each style parameter of the root in this variant. */
    val styleDefaults: MutableMap<String, PenpotCode> = mutableMapOf()

    /**
     * The design's value of the parameters that have one in this variant, as the `fr` of
     * `columnWeights`, by parameter.
     */
    val paramDefaults: MutableMap<String, String> = mutableMapOf()

    /** The weight of the layer of each `fr` column of a grid, as `columnWeights[0]`. */
    internal val columnWeights: MutableMap<PenpotShape, String> = mutableMapOf()

    /** The size of each fill of a progress track, as `fillMaxWidth(progress)`. */
    internal val progressSizes: MutableMap<PenpotShape, ProgressSize> = mutableMapOf()

    /** The fills of a progress track that were reported, so their size isn't again. */
    internal val reportedFills: MutableSet<PenpotShape> = mutableSetOf()

    /**
     * The interaction sources of the clicks whose press is drawn over the content, by name, with
     * what they are before a remembered one, as `interactionSource ?: `.
     */
    val clickSources: MutableMap<String, String> = mutableMapOf()

    /** The space around the clicked layers whose neighbors are near. */
    internal val clickSpaces: MutableMap<PenpotShape, Call> = java.util.IdentityHashMap()

    /** The design's content of each slot marked with `()` in this variant, by parameter. */
    val slotDefaults: MutableMap<String, Call> = mutableMapOf()

    /** The colors that each slot takes and this variant doesn't give: see [slotColors]. */
    val unspecified: MutableMap<String, Set<String>> = mutableMapOf()

    /** The copies that the items of each list draw, by the parameter of the item. */
    val itemCopies: MutableMap<String, List<ItemCopy>> = mutableMapOf()

    /** The layers marked as slots, as `value()`, whose size is the caller's. */
    internal val slotLayers: MutableSet<PenpotShape> = mutableSetOf()

    /** The layers that a copy hides whose parameter is null without them. */
    internal val nullableLayers: MutableSet<PenpotShape> = mutableSetOf()

    /** When a layer that a copy hides is drawn, as `icon != null`. */
    internal val conditions: MutableMap<PenpotShape, String> = mutableMapOf()

    internal val paramLayers: MutableMap<String, String> = mutableMapOf()

    /** The parameter of each picture that a blurred copy draws again: see [blurredCopies]. */
    internal val pictureParams: MutableMap<PenpotShape, String> = mutableMapOf()

    /** The pictures that the glow behind them draws again: see [pictureGlow]. */
    internal val glowPictures: MutableSet<PenpotShape> = mutableSetOf()

    /**
     * The pictures that are a blurred copy of another one of this variant, as the glow behind a
     * photo, by that picture: the same image, one blurred, or inside a blurred board, and the other
     * one not. Both are always the same picture, so they share its parameter. With two pictures of
     * the same image, which one it copies isn't known, so each one keeps its own.
     */
    internal val blurredCopies: Map<PenpotShape, PenpotShape> by lazy {
        val pictures: MutableList<Pair<PenpotShape, Boolean>> = mutableListOf()
        fun collect(shape: PenpotShape, isInBlur: Boolean) {
            val isBlurred: Boolean = isInBlur || shape.blur?.type == LayerBlur
            if (generator.isPicture(shape) && shape.componentKind != PenpotComponentKind.Icon) {
                pictures += shape to isBlurred
            }
            if (shape.component == null) {
                shape.children.forEach { collect(it, isBlurred) }
            }
        }
        collect(variant.root, isInBlur = false)
        val (blurred, sharp) = pictures.partition { it.second }
        blurred
            .mapNotNull { (copy) ->
                sharp
                    .map { it.first }
                    .filter { it.hasPictureOf(copy) }
                    .distinctBy { it.name }
                    .singleOrNull()
                    ?.let { copy to it }
            }
            .toMap()
    }

    internal fun PenpotShape.hasPictureOf(other: PenpotShape): Boolean {
        if (component != null || other.component != null) return component == other.component
        val image: JsonElement? = fills.firstNotNullOfOrNull { it["image"] }
        return image != null && image == other.fills.firstNotNullOfOrNull { it["image"] }
    }

    /** The copies reported as neither a list nor different parameters, once. */
    internal val repeatedCopies: MutableSet<PenpotShape> = mutableSetOf()

    /**
     * The editable texts of a text field: its `value` and its `placeholder`. The ones of a code are
     * in its cells.
     */
    internal val hasTexts: Boolean =
        writing.marks.textField != null && writing.marks.textField != PenpotTextField.Code
    internal val valueLayer: PenpotShape? =
        if (hasTexts) textLayer(variant.root, FieldValue) else null
    internal val placeholderLayer: PenpotShape? =
        if (hasTexts) textLayer(variant.root, FieldPlaceholder) else null

    internal val isPassword: Boolean = writing.marks.textField == PenpotTextField.Password

    /** The copy of a text field that a password without its own `value` hides. */
    internal val passwordCopy: PenpotShape? =
        if (isPassword && valueLayer == null && placeholderLayer == null) {
            copies(variant.root)
                .filter { copy ->
                    val field: PenpotTextField? =
                        generator.componentsByName[copy.component]?.marks?.textField
                    field != null &&
                        field != PenpotTextField.Password &&
                        field != PenpotTextField.Code
                }
                .singleOrNull()
        } else null

    /** The layer that shows and hides the text of a password. */
    internal val visibilityLayer: PenpotShape? =
        if (isPassword) {
            layers(variant.root).firstOrNull {
                it.name.trim().equals(VisibilityLayer, ignoreCase = true)
            }
        } else null

    /** The cells of a code. */
    internal var codeCells: CodeCells? = null

    /** The layers of a calendar, whose days its dates give. */
    val calendarLayers: PenpotCalendarLayers? =
        writing.marks.calendar?.let { view ->
            (PenpotCalendarLayers.of(view, variant.root) as? PenpotCalendarLayers.Result.Found)
                ?.layers
        }

    /** The sizes and the gaps of the days of a calendar. */
    var calendarStyle: PenpotCalendarStyle? = null

    /** If the names of the days of the weekend of a calendar have a background. */
    var marksWeekend: Boolean = false

    /** The folder of the colors that change with the month of a calendar. */
    var monthColors: String? = null

    fun build() {
        checkTextField()
        if (errorState != null) {
            behavior(
                variant.root,
                name = PenpotFieldStates.Error,
                type = "String?",
                default = "null",
                content = PenpotParameterContent.Error(requireNotNull(writing.marks.error)),
                doc =
                    "the message of the error that `${writing.marks.error}` shows, or null without " +
                        "one. The field is drawn with an error until it is null: when to " +
                        "check its text is of its caller.",
            )
        }
        root = node(variant.root, Parent.Root, parentShape = null)?.let(::hoverArea)
        if (writing.marks.shadowFromImage) root = root?.let(::shadowsFromImage)
    }

    /** The photo whose color its drop shadows and gradients take, with `@shadow-from-image`. */
    var imagePhoto: Param? = null

    /** Its drop shadows or gradients take the color of [imagePhoto]. */
    var usesImageColor: Boolean = false

    /** Its keys move the focus, with the `FocusManager` of the composition. */
    var usesFocusManager: Boolean = false

    /** The drawings of this variant of a field with the focus and with an error. */
    internal val index: Int = writing.component.variants.indexOf(variant)
    internal val focusedState: PenpotDrawnStates.State? =
        if (writing.hasFieldCopy) null else writing.drawnStates.focused.getOrNull(index)
    internal val errorState: PenpotDrawnStates.State? =
        if (writing.hasFieldCopy) null else writing.drawnStates.error.getOrNull(index)

    /** Its drawing under the pointer, if the design has one. */
    internal val hoverState: PenpotDrawnStates.State? = writing.drawnStates.hover.getOrNull(index)

    /** What changes with those states, by the name that the code gives it. */
    val stateValues: MutableMap<String, StateValue> = mutableMapOf()

    /** What is over the copy of its field needs the height of its message. */
    var usesFieldMessage: Boolean = false

    /** The box of its field gives it the focus: see [isFieldArea]. */
    var usesFieldFocus: Boolean = false

    /** As [PenpotComponentGenerator.isSet], for the shapes that a variant draws. */
    internal fun PenpotShape.isSet(key: String, value: Double?, nothing: Double = 0.0): Boolean =
        generator.run {
            this@isSet.isSet(key, value, nothing)
        }

    internal fun PenpotShape.what(): String =
        when {
            this === variant.root -> "the root ${if (type == "frame") "board" else type}"
            component != null -> "the copy `$name`"
            type == "frame" -> "board `$name`"
            else -> "$type `$name`"
        }

    internal fun PenpotShape.prefix(): String = "${what()}: "

    /** A layer that is only drawn if something is true. */
    internal fun Call.isCondition(): Boolean = function.startsWith("if (")

    /** The call to [name], this one or one of its modifiers, with the arguments [added]. */
    internal fun Call.withArguments(name: String, added: List<Arg>): Call =
        when {
            function == name -> copy(arguments = arguments + added)
            isCondition() -> copy(children = children?.map { it.withArguments(name, added) })
            else ->
                copy(
                    modifiers =
                        modifiers.map {
                            if (it.function != name) it
                            else it.copy(arguments = it.arguments + added)
                        }
                )
        }

    /** The texts under a field that its error shows, which take their space with them. */
    internal val animatedMessages: MutableSet<PenpotShape> =
        java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

    /** The gap between the layers of each board, as it is in the code. */
    internal val flowGaps: MutableMap<PenpotShape, String> = java.util.IdentityHashMap()

    /** The sum of the two sides of a padding along [horizontal]. */
    internal fun Map<String, Double>.along(horizontal: Boolean): Double {
        val (start: String, end: String) = if (horizontal) "p4" to "p2" else "p1" to "p3"
        return (this[start] ?: 0.0) + (this[end] ?: 0.0)
    }

    /** This style with [textAlign], unless the design aligns the text itself. */
    internal fun TextStyleCall.aligned(textAlign: String?): TextStyleCall {
        if (textAlign == null || call.arguments.any { it.name == "textAlign" }) return this
        writing.imports += PenpotComponentImports.TextAlign
        val arguments: List<Arg> = call.arguments + Arg("textAlign", textAlign)
        return copy(call = Call(call.function, arguments))
    }

    /** If all its layers are copies of one component, as the cells of a code. */
    internal val PenpotShape.hasCells: Boolean
        get() =
            children.size > 1 &&
                children.all {
                    it.component != null && it.componentKind == PenpotComponentKind.Component
                } &&
                children.map { it.component }.distinct().size == 1

    /** This text in the code, as `"|"`. */
    internal fun String.literal(): String =
        asIterable().joinToString(separator = "", prefix = "\"", postfix = "\"") {
            when (it) {
                '\\',
                '"',
                '$' -> "\\$it"
                '\n' -> "\\n"
                else -> it.toString()
            }
        }

    /** The arguments in one order in every variant of [copy], if one of them misses some. */
    internal fun List<SlotArgument>.inSlotOrder(copy: PenpotShape): List<SlotArgument> {
        val name: String = copy.name.trim()
        fun copies(shape: PenpotShape): List<PenpotShape> =
            listOf(shape).filter {
                it.componentKind == PenpotComponentKind.Component && it.name.trim() == name
            } + shape.children.flatMap(::copies)
        val styles: List<List<String>> =
            writing.component.variants
                .flatMap { copies(it.root) }
                .filter { it.component != null }
                .map { other -> slotStyles(other).map { it.name } }
                .distinct()
        if (styles.size <= 1) return this
        val order: List<String> = styles.flatten().distinct().sorted()
        return sortedBy { order.indexOf(it.name) }
    }

    /** The colors in the order of [slotColors] first, the same in every variant of [copy]. */
    internal fun List<SlotArgument>.sortedColors(copy: PenpotShape): List<SlotArgument> {
        val order: List<String> = slotColors(copy)
        if (order.isEmpty()) return this
        val (colors: List<SlotArgument>, others: List<SlotArgument>) =
            partition { it.type == ColorType }
        return colors.sortedBy { order.indexOf(it.name) } + others
    }

    /** The width of these items in the [list], with its gaps and its padding. */
    internal fun List<PenpotShape>.contentWidth(list: PenpotShape): Double =
        sumOf { it.width } +
            (size - 1) * (list.gap["columnGap"] ?: 0.0) +
            (list.padding["p2"] ?: 0.0) +
            (list.padding["p4"] ?: 0.0)

    /** The parameters of the styles that the copies change, by layer. */
    internal val styleParameters: MutableMap<Pair<String, PenpotLayerStyle>, String> =
        mutableMapOf()

    internal fun PenpotShape.hasMinimum(key: String, value: Double?): Boolean =
        value != null && isSet(key, value)

    internal fun Extent.call(horizontal: Boolean): Call? =
        when (this) {
            is Extent.Fill ->
                call.also {
                    when (it.function) {
                        "fillMaxWidth" -> writing.imports += PenpotComponentImports.FillMaxWidth
                        "fillMaxHeight" -> writing.imports += PenpotComponentImports.FillMaxHeight
                    }
                }
            is Extent.Token ->
                if (horizontal) {
                    writing.imports += PenpotComponentImports.Width
                    Call("width", listOf(Arg(null, reference)))
                } else {
                    writing.imports += PenpotComponentImports.Height
                    Call("height", listOf(Arg(null, reference)))
                }
            is Extent.Minimum -> {
                writing.imports +=
                    if (horizontal) PenpotComponentImports.WidthIn
                    else PenpotComponentImports.HeightIn
                Call(
                    if (horizontal) "widthIn" else "heightIn",
                    listOf(Arg("min", reference)),
                )
            }
            Extent.Shrink -> Call("weight", listOf(Arg(null, "1f"), Arg("fill", "false")))
            is Extent.Ratio -> call.also { writing.imports += PenpotComponentImports.AspectRatio }
            is Extent.Copied -> call
            Extent.Content -> null
        }

    /**
     * The layer of each row of one line that gives way when they don't fit, so none of them is cut:
     * it takes the width that the others leave, up to its own, and its texts end with an ellipsis
     * or wrap. It is the first one with a text that wraps in some copy, else the first one without
     * a value, as an amount or a count, which stay whole, else the first one. The last layer of a
     * row already takes what the ones before it leave. No layer gives way in a row that scrolls,
     * with a layer that fills it, which does, or in a row of equals: see
     * [PenpotTextLines.areEquals].
     */
    internal val yieldingLayers: Set<PenpotShape> by lazy {
        allLayers().mapNotNull(::yieldingLayer).toSet()
    }

    /**
     * This layer of the row [layout] without the weight that a `Row` needs to share its width: the
     * row of equal shares gives each layer its part. It is looked for in what only repeats or hides
     * the layers.
     */
    internal fun Call.withoutShare(layout: String): Call {
        if (layout != equalSharesRow()) return this
        val passes: Boolean =
            function == "repeat" ||
                function.endsWith(".forEach") ||
                function.endsWith(".forEachIndexed") ||
                isCondition()
        if (passes) return copy(children = children?.map { it.withoutShare(layout) })
        return copy(
            modifiers =
                modifiers.filterNot { modifier ->
                    modifier.function == "weight" &&
                        modifier.arguments.map(Arg::value) == listOf("1f")
                }
        )
    }

    /** The variant is a disabled one, as `state=disabled`, so its clicks do nothing. */
    internal val isDisabled: Boolean =
        variant.properties.values.any { it.trim().equals("disabled", ignoreCase = true) }
}
