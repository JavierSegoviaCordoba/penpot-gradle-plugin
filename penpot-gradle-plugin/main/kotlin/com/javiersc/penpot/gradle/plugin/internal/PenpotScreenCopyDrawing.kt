package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.abs
import kotlinx.serialization.json.JsonObject

/**
 * An icon straight in the screen, as `SampleIcon(imageVector = …, tint = …)`, drawn as the
 * components draw theirs: with the color token of its drawing, and the one of its stroke.
 */
internal fun PenpotScreenWriter.icon(
    node: JsonObject,
    copy: JsonObject,
    parent: ScreenParent,
    indent: Int,
): String {
    val name: String = node.string("name").orEmpty()
    val colors: Set<String?> = PenpotScreenDrawings.colors(node)
    val color: String? = colors.singleOrNull()
    if (color == null) {
        val fix: String =
            if (colors.size > 1) "apply one color token to all of its drawing, as it has one color"
            else "apply a color token to its drawing"
        problem(
            PenpotScreenRule.Tokens,
            "the color of the icon `$name` has no token: $fix",
        )
        return ""
    }
    val strokes: Set<String?> =
        PenpotScreenDrawings.tokens(node, "strokes", PenpotScreenDrawings.StrokeWidthKeys)
    val isScaled: Boolean = isScaled(node)
    // Penpot keeps the width of a stroke at any size, and the code scales the drawing
    if (strokes.size > 1 || isScaled && null in strokes) {
        problem(
            PenpotScreenRule.Tokens,
            "the icon `$name` has another size than in its component, and the width of its stroke has no token: apply one border token to its drawing",
        )
        return ""
    }
    val vector: String = drawing(node, "`$name`") ?: return ""
    val tint: String = token(color, "the color of the icon `$name`") ?: return ""
    val stroke: String? =
        strokes.singleOrNull()?.let {
            token(it, "the stroke of the icon `$name`")
        }
    val spins: Boolean = PenpotMarks.ofCopy(node.strings("marks")).spins
    val arguments: List<String> =
        listOfNotNull("imageVector = $vector", "tint = $tint") +
            drawingModifier(
                margins(node) +
                    size(node, parent) +
                    listOfNotNull(clickSpaces[node], if (spins) spin() else null),
                indent,
            ) +
            listOfNotNull(stroke?.let { "stroke = $it" })
    return drawingCall("${generator.theme.removeSuffix("Theme")}Icon", arguments, indent)
}

/** Whether a copy of a drawing has another size than its main. */
internal fun PenpotScreenWriter.isScaled(node: JsonObject): Boolean =
    listOf("width" to "mainWidth", "height" to "mainHeight").any { (own, main) ->
        val size: Double = node.double(own) ?: return@any false
        abs(size - (node.child("copy")?.double(main) ?: size)) > SizeTolerance
    }

/** An image straight in the screen, cut by the corners of its copy. */
internal fun PenpotScreenWriter.image(node: JsonObject, parent: ScreenParent, indent: Int): String {
    val painter: String = drawing(node, "`${node.string("name")}`") ?: return ""
    val shape: String? = shape(node)
    if (shape != null) imports += "androidx.compose.ui.draw.clip"
    imports += "androidx.compose.foundation.Image"
    val mask: PenpotMask? = generator.masks[node.child("copy")?.string("component")]
    val marks: PenpotMarks = PenpotMarks.ofCopy(node.strings("marks"))
    marks.errors.forEach {
        problem(PenpotScreenRule.Marks, "`${node.string("name")}`: $it")
    }
    val shadow: String? =
        when {
            marks.glow != null && mask != null -> {
                problem(
                    PenpotScreenRule.Marks,
                    "`${node.string("name")}` is `${written(PenpotMarks.Glow, marks.glow.value)}`, and its image is a mask, which the theme paints with one color: remove the mark, and apply a shadow token to it",
                )
                null
            }
            marks.glow != null -> glow(node, marks.glow, painter, shape, crops = false)
            (node.double("shadows") ?: 0.0) > 0 -> shadow(node, shape)
            else -> null
        }
    val modifiers: List<String> =
        margins(node) +
            size(node, parent) +
            listOfNotNull(clickSpaces[node], shadow, shape?.let { "clip($it)" }) +
            mask?.let { maskPaint(node, it, shape) }.orEmpty() +
            listOfNotNull(scaledBorder(node, shape).takeIf { mask == null })
    val arguments: List<String> =
        listOf("painter = $painter", "contentDescription = null") +
            listOfNotNull(mask?.let { maskColor(node, it) }) +
            drawingModifier(modifiers, indent)
    return drawingCall("Image", arguments, indent)
}

/**
 * The stroke of an image of another size than its main. The one of its drawing is scaled with it,
 * so the corners of the copy, which Penpot does not scale, would cut it.
 */
internal fun PenpotScreenWriter.scaledBorder(node: JsonObject, shape: String?): String? =
    if (shape == null || (node.double("strokes") ?: 0.0) == 0.0 || !isScaled(node)) null
    else border(node, shape)

/** The color of the theme for the layers of the [mask] that [node] draws. */
internal fun PenpotScreenWriter.maskColor(node: JsonObject, mask: PenpotMask): String? {
    val color: String = token(mask.color, "the color of `${node.string("name")}`") ?: return null
    imports += "androidx.compose.ui.graphics.ColorFilter"
    return "colorFilter = ColorFilter.tint($color)"
}

/** The background and the border of the board of the [mask] that [node] draws. */
internal fun PenpotScreenWriter.maskPaint(
    node: JsonObject,
    mask: PenpotMask,
    shape: String?,
): List<String> {
    val name: String = node.string("name").orEmpty()
    val background: String? =
        mask.background
            ?.let { token(it, "the fill of `$name`") }
            ?.let { color ->
                imports += "androidx.compose.foundation.background"
                "background(color = $color)"
            }
    // A copy can hide the stroke
    val isBordered: Boolean = (node.double("strokes") ?: 0.0) > 0
    val border: String? =
        mask.border
            ?.takeIf { isBordered }
            ?.let { stroke ->
                val color: String? = stroke.paint.token?.let { token(it, "the stroke of `$name`") }
                val width: String? = stroke.widthToken?.let { token(it, "the stroke of `$name`") }
                if (stroke.widthToken == null) {
                    problem(
                        PenpotScreenRule.Tokens,
                        "`$name`: the width of its stroke has no token: apply a border token to it in `${node.child("copy")?.string("component")}`",
                    )
                }
                if (color == null || width == null) return@let null
                imports += "androidx.compose.foundation.border"
                "border(width = $width, color = $color${shape?.let { ", shape = $it" }.orEmpty()})"
            }
    return listOfNotNull(background, border)
}

internal fun PenpotScreenWriter.drawingModifier(
    modifiers: List<String>,
    indent: Int,
): List<String> =
    if (modifiers.isEmpty()) emptyList()
    else listOf("modifier = Modifier${chain(modifiers, indent + 1)}")

internal fun PenpotScreenWriter.drawingCall(
    function: String,
    arguments: List<String>,
    indent: Int,
): String {
    val pad: String = "    ".repeat(indent)
    return "$pad$function(\n" + arguments.joinToString("") { "$pad    $it,\n" } + "$pad)\n"
}

/** An icon of an item of a list, drawn as its component says. */
internal fun PenpotScreenWriter.itemIcon(
    node: JsonObject,
    icons: ScreenItemIcons,
    parent: ScreenParent,
    indent: Int,
): String {
    val pad: String = "    ".repeat(indent)
    val name: String = node.string("name").orEmpty()
    val values: Map<String, String?> =
        (if (node === icons.item) icons.values[""] else icons.values[name])
            ?: run {
                problem(
                    PenpotScreenRule.Unsupported,
                    "`$name` is an icon in an item of `${icons.api.penpotName}`, which doesn't say how it is drawn",
                )
                return ""
            }
    // The design can paint each item, as the stars that a review doesn't have
    val color: String? = PenpotScreenDrawings.colors(node).singleOrNull()
    val tint: String? = color?.let { token(it, "the color of the icon `$name`") } ?: values["tint"]
    if (tint == null) {
        problem(
            PenpotScreenRule.Tokens,
            "`$name` in an item of `${icons.api.penpotName}` has no color token: apply one",
        )
        return ""
    }
    val vector: String = drawing(node, "`$name`") ?: return ""
    val spins: Boolean = PenpotMarks.ofCopy(node.strings("marks")).spins
    val modifiers: List<String> =
        margins(node) + size(node, parent) + listOfNotNull(if (spins) spin() else null)
    val arguments: List<String> =
        listOfNotNull(
            "imageVector = $vector",
            "tint = $tint",
            modifiers
                .takeIf { it.isNotEmpty() }
                ?.let { "modifier = Modifier${chain(it, indent + 1)}" },
            values["stroke"]?.let { "stroke = $it" },
        )
    if (arguments.any { Regex("""\.dp\b""").containsMatchIn(it) })
        imports += "androidx.compose.ui.unit.dp"
    return "$pad${icons.api.iconFunction}(\n" +
        arguments.joinToString("") { "$pad    $it,\n" } +
        "$pad)\n"
}

internal fun PenpotScreenWriter.marks(layer: JsonObject): Set<String> =
    PenpotScreenReferences.marks(layer)

/**
 * The call of the composable of a copy: its variant, and its texts and callbacks as parameters of
 * the screen, its icons and images as the ones of the theme, and the copies inside it as calls too.
 */
internal fun PenpotScreenWriter.call(
    node: JsonObject,
    path: List<String>,
    modifier: String?,
    passed: List<String>,
    indent: Int,
    itemValues: Map<String, PenpotItemArgument> = emptyMap(),
): String {
    val copy: JsonObject = node.child("copy")!!
    val component: String = copy.string("component").orEmpty()
    val where: String = "`${path.joinToString(" › ")}`"
    val own: PenpotMarks = PenpotMarks.ofCopy(node.strings("marks"), generator.customMarks)
    own.errors.forEach { problem(PenpotScreenRule.Marks, "$where: $it") }
    if (own.glow != null) {
        problem(
            PenpotScreenRule.Marks,
            "$where is `${written(PenpotMarks.Glow, own.glow.value)}`, but its component, `$component`, draws its picture: write the mark there, in the name of the picture, or remove it",
        )
    }
    // A slot that the copy around it marks as `@not-focusable`
    val skipped: Boolean = slotNotFocusable
    slotNotFocusable = false
    val modifier: String? =
        if (!skipped) modifier
        else {
            imports += PenpotKeyboard.FocusPropertiesImport
            (modifier ?: "Modifier") + chain(listOf(PenpotKeyboard.NotFocusable), indent + 1)
        }
    // A copy marked in its name with a mark of the project is written by hand
    if (own.custom != null) return handWrittenCall(node, component, modifier)
    // A copy of one marked in its main, in a slot of another copy
    if (component in generator.handWritten) {
        return handWrittenCall(node, component, modifier, path.dropLast(1))
    }
    val api: PenpotComponentApi? = generator.apis[component]
    if (api == null) {
        problem(
            PenpotScreenRule.Copies,
            "$where is a copy of `$component`, which isn't generated",
            cause = component.takeIf { it in generator.failed },
        )
        // Only it is a box, and not the copy or the list that it is in
        boxed += problems.lastIndex
        return faultCode(node, emptyList(), indent, modifier ?: "Modifier").trim()
    }
    val unresolved: List<String> = unresolved(node)
    if (unresolved.isNotEmpty()) {
        problem(
            PenpotScreenRule.Copies,
            "$where has layers that aren't in `$component` anymore (${unresolved.take(3).joinToString { "`$it`" }}…): update the library in the Penpot file of the screen",
        )
        boxed += problems.lastIndex
        // The hidden ones draw nothing, and the ones made again draw what the copy says
        if (lacksDrawn(node, mainOf(copy))) {
            return faultCode(node, emptyList(), indent, modifier ?: "Modifier").trim()
        }
    }
    if (api.calendar != null) return calendarCall(node, api, path, modifier, indent)
    val pad: String = "    ".repeat(indent)
    val inherited: PenpotEnter? = slotEnter
    slotEnter = null
    val marks: ScreenCopyBehavior = copyMarks(node, api, where, path, passed, inherited)
    val arguments: MutableList<String> = mutableListOf()
    val values: MutableMap<String, String> = mutableMapOf()
    slotEnter = marks.slotEnter
    // The copies in its slots scroll with it
    val outerScroll: String? = scrollingRow
    val outerParameters: MutableList<Pair<PenpotComponentParameter, String>> = drawnParameters
    drawnParameters = mutableListOf()
    if (marks.scrolls) scrollingRow = where
    for (parameter: PenpotComponentParameter in api.parameters) {
        val marked: String? = marks.arguments[parameter.name]
        if (marked != null) {
            arguments += "${parameter.argument} = $marked"
            values[parameter.name] = marked
            continue
        }
        if (parameter.name in passed) {
            arguments += "${parameter.argument} = ${parameter.name}"
            values[parameter.name] = parameter.name
            continue
        }
        // As the component draws its items, as the color of the links of a footer
        val itemValue: PenpotItemArgument? = itemValues[parameter.name]
        if (itemValue != null && parameter.hasDefault) {
            arguments += "${parameter.argument} = ${itemValue.code}"
            imports += itemValue.imports
            continue
        }
        if (parameter.name == ShapeParameter && parameter.hasDefault) {
            val corners: String? = cornersOverride(node, api)
            if (corners != null) {
                arguments += "${parameter.argument} = $corners"
                continue
            }
        }
        if (parameter.name == ContainerColorParameter && parameter.hasDefault) {
            val color: String? = fillOverride(node, api)
            if (color != null) {
                arguments += "${parameter.argument} = $color"
                continue
            }
        }
        val style: PenpotLayerStyle? =
            generator.RootParameters.entries
                .firstOrNull { it.value == parameter.name && it.key in generator.RootStyles }
                ?.key
                ?.takeIf { parameter.hasDefault }
        if (style != null) {
            val main: JsonObject? = generator.mains[component].orEmpty().firstOrNull()
            if (PenpotLayerStyles.changes(node, main)[style] == true) {
                style(node, style)?.let { arguments += "${parameter.argument} = $it" }
                continue
            }
        }
        slotNotFocusable =
            parameter.content == PenpotComponentParameter.Content.Slot &&
                parameter.layer in marks.notFocusableSlots
        argument(node, copy, api, parameter, path, indent + 1)?.let {
            arguments += "${parameter.argument} = $it"
            values[parameter.name] = it
            drawnParameters += parameter to it
            // A button of the board, which Enter clicks in a field marked to submit
            if (marks.isButton && parameter.name == ClickCallback && literal == 0) {
                submitButtons += ScreenSubmitButton(where, it, parameter.isNullable, marks.submits)
            }
        }
    }
    scrollingRow = outerScroll
    slotEnter = null
    slotNotFocusable = false
    if (literal == 0 && !drawsNotice) {
        val isClickedWhole: Boolean =
            ownClickable(node, api) != null && ClickCallback !in api.parameters.map { it.name }
        clickActions(node, api, path, isClickedWhole)
    }
    drawnParameters = outerParameters
    val keys: List<String> = keyModifiers(marks, values, path, where)
    val modifiers: String? =
        when {
            marks.modifiers.isEmpty() && keys.isEmpty() -> modifier
            else -> (modifier ?: "Modifier") + chain(marks.modifiers + keys, indent + 1)
        }
    modifiers?.let { arguments += "modifier = $it" }
    return "${api.function}(\n" + arguments.joinToString("") { "$pad    $it,\n" } + "$pad)"
}
