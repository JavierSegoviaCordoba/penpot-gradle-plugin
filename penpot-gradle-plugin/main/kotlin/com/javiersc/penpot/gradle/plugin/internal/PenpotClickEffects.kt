package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The effects of the clicks of the generated components: the hover, the focus, the press and the
 * area that is clicked. Their file is shared by all the components, and its values are tokens of
 * the design, or the ones here without them.
 */
internal object PenpotClickEffects {

    /** The optional tokens of the effects, and their values in a design without them. */
    enum class Token(val token: String, val type: String, val value: String) {
        Hover("opacity.hover", "Float", "0.12f"),
        Focus("opacity.focus", "Float", "0.12f"),
        Pressed("opacity.pressed", "Float", "0.2f"),
        Radius("radius.click", "Dp", "12.dp"),
        SpaceX("space.click.x", "Dp", "12.dp"),
        SpaceY("space.click.y", "Dp", "8.dp"),
        Gap("space.click.gap", "Dp", "4.dp"),
        Size("size.click", "Dp", "48.dp"),
        Backdrop("color.surface", "Color", "Color.Unspecified"),
        Raised(
            "shadow.raised",
            "List<Shadow>",
            "listOf(Shadow(radius = 12.dp, color = Color.Black, offset = DpOffset(0.dp, 4.dp), " +
                "alpha = 0.2f))",
        ),
    }

    /** What the effects of a click cover, as the `DesignClickKind` of the generated code. */
    enum class Kind {
        /** The layer, with its corners, as a button or a card. */
        Layer,
        /** A circle around a layer that is only an icon. */
        Circle,
        /** The layer and some space around it, as a link or a row without a background. */
        Around,
    }

    /** What a clicked layer without a background says of the space around its content. */
    data class Look(
        val kind: Kind,
        /** It has space of its own at both sides of its content, so the effects end with it. */
        val hasSides: Boolean = false,
        /** It has space of its own above and below its content. */
        val hasTops: Boolean = false,
        /** It is a row between the lines of a list, which the effects don't touch. */
        val isListed: Boolean = false,
    ) {
        /** The arguments of its click, as `hasSides`. */
        val flags: List<String>
            get() =
                listOfNotNull(
                    "hasSides".takeIf { hasSides },
                    "hasTops".takeIf { hasTops },
                    "isListed".takeIf { isListed },
                )
    }

    /** A layer of this size without texts is only an icon. */
    fun isIconSized(width: Double, height: Double): Boolean =
        maxOf(width, height) <= minOf(minOf(width, height) * IconRatio, IconSize)

    /** If something in the [screens] has a click, of its component, of its own or with a link. */
    fun isInScreens(screens: JsonObject): Boolean {
        fun isClicked(element: JsonElement): Boolean =
            when (element) {
                is JsonObject ->
                    "interactions" in element ||
                        element.facts.clickable != null ||
                        element.values.any(::isClicked)
                is JsonArray -> element.any(::isClicked)
                is JsonPrimitive -> false
            }
        return isClicked(screens)
    }

    /** The name of the function that makes a layer clickable, for the theme [prefix]. */
    fun click(prefix: String): String = "${prefix.decapitalized()}Click"

    /** The name of the modifier of a field whose click goes to another screen. */
    fun over(prefix: String): String = "${prefix.decapitalized()}ClickOver"

    /** The name of the function of the shadow of a button that rises. */
    fun rise(prefix: String): String = "${prefix.decapitalized()}Rise"

    /** The name of the modifier of a board with a background, which the effects inside keep off. */
    fun bounds(prefix: String): String = "${prefix.decapitalized()}ClickBounds"

    /** The name of the modifier of a copy with neighbors that are clicked too. */
    fun space(prefix: String): String = "${prefix.decapitalized()}ClickSpace"

    fun kind(prefix: String, kind: Kind): String = "${prefix}ClickKind.${kind.name}"

    /** A layer that is clicked, whose [kind] and size say the space that it needs around. */
    class Clicked(val kind: Kind, val width: Double, val height: Double) {

        private val missingX: Double = maxOf(0.0, Size - width) / 2

        private val missingY: Double = maxOf(0.0, Size - height) / 2

        val x: Double = if (kind == Kind.Around) maxOf(SpaceX, missingX) else missingX

        val y: Double = if (kind == Kind.Around) maxOf(SpaceY, missingY) else missingY

        /** What the circle of an icon takes at each side of it. */
        val circleX: Double = maxOf(0.0, Size - 2 * Gap - width) / 2

        val circleY: Double = maxOf(0.0, Size - 2 * Gap - height) / 2
    }

    /** A distance of the design, which can be the sum of several ones. */
    class Distance private constructor(val value: Double, private val codes: List<() -> String?>) {

        /** The one that [code] reads from its token, or null if it is 0. */
        constructor(value: Double, code: () -> String?) : this(value, listOf(code))

        /** How its tokens are read, in the order of the sum, without the ones that are 0. */
        fun tokens(): List<String> = codes.mapNotNull { it() }

        operator fun plus(other: Distance): Distance =
            Distance(value + other.value, codes + other.codes)
    }

    /**
     * The layer next to a clicked one, if it [hasClicks] too, and its [margin] at that side. The
     * text of a field, if it [isField], is in the same box as the icon next to it.
     */
    class Neighbor(val hasClicks: Boolean, val margin: Distance, val isField: Boolean = false)

    /** Where a clicked layer is: the gaps to its neighbors, and the edges of its board. */
    class Place(
        val isVertical: Boolean,
        val before: Neighbor?,
        val after: Neighbor?,
        /** The gap to its neighbors, or null if the board spreads them. */
        val gap: Distance?,
        /** The gap between the lines of a board that wraps, or null with one line. */
        val lines: Distance?,
        /** The top, right, bottom and left padding of a board with a background, or null. */
        val padding: List<Distance>?,
        /** The top, right, bottom and left margin of the clicked layer, which is room too. */
        val margin: List<Distance>,
    )

    /**
     * The arguments of the modifier [space] of a [clicked] layer at [place], for the sides without
     * room for its area and its effects: two that are clicked share the gap between them.
     */
    fun spaces(clicked: Clicked, place: Place): List<Pair<String, PenpotCode>> {
        fun Distance.limit(needed: Double, isShared: Boolean): Limit? {
            val room: Double = if (isShared) value / 2 else value
            if (room >= needed) return null
            val tokens: List<String> = tokens()
            if (tokens.isEmpty()) return Limit(room, PenpotCode.NoDp)
            val code: String = tokens.joinToString(" + ")
            if (!isShared) return Limit(room, PenpotCode(code))
            return Limit(room, PenpotCode(if (tokens.size > 1) "($code) / 2" else "$code / 2"))
        }
        fun neighbor(neighbor: Neighbor, side: Int, needed: Double): Limit? =
            when {
                // The area can be over a layer that isn't clicked, but not the effects of a link
                !neighbor.hasClicks && clicked.kind != Kind.Around -> null
                else ->
                    place.gap
                        ?.plus(place.margin[side])
                        ?.plus(neighbor.margin)
                        ?.limit(needed, isShared = neighbor.hasClicks)
            }
        // The circle of an icon doesn't cover the layer next to it, which isn't clicked. In a field
        // it has the same air to the edges of its box, whatever the gap to its text is
        fun near(neighbor: Neighbor?, side: Int, needed: Double): Limit? =
            neighbor
                ?.takeIf { clicked.kind == Kind.Circle && !it.hasClicks && !it.isField }
                ?.let { place.gap?.plus(place.margin[side])?.plus(it.margin) }
                ?.limit(needed, isShared = false)
        val along: Double = if (place.isVertical) clicked.y else clicked.x
        val across: Double = if (place.isVertical) clicked.x else clicked.y
        fun edge(side: Int, needed: Double): Limit? =
            place.padding?.get(side)?.plus(place.margin[side])?.limit(needed, isShared = false)
        fun line(side: Int): Limit? =
            place.lines?.limit(across, isShared = true) ?: edge(side, across)
        val (first: Int, last: Int) = if (place.isVertical) 0 to 2 else 3 to 1
        var before: Limit? =
            if (place.before == null) edge(first, along) else neighbor(place.before, first, along)
        var after: Limit? =
            if (place.after == null) edge(last, along) else neighbor(place.after, last, along)
        // The effects of a link in a row have the same air at both sides, the smaller one. Without
        // any air at one side they stay as they are, as glued to both would be worse
        if (!place.isVertical && clicked.kind == Kind.Around) {
            val smaller: Limit? = listOfNotNull(before, after).minByOrNull { it.room }
            if (smaller != null && smaller.room > 0.0) {
                before = smaller
                after = smaller
            }
        }
        val sides: Map<Int, Limit?> =
            mapOf(
                first to before,
                last to after,
                (if (place.isVertical) 3 else 0) to line(if (place.isVertical) 3 else 0),
                (if (place.isVertical) 1 else 2) to line(if (place.isVertical) 1 else 2),
            )
        val circle: Double = if (place.isVertical) clicked.circleY else clicked.circleX
        val near: Map<Int, Limit?> =
            mapOf(
                first to near(place.before, first, circle),
                last to near(place.after, last, circle),
            )
        val names: List<Pair<String, Int>> =
            listOf("start" to 3, "top" to 0, "end" to 1, "bottom" to 2)
        return names.mapNotNull { (name, side) -> sides[side]?.let { name to it.code } } +
            names.mapNotNull { (name, side) ->
                near[side]?.let { "near${name.replaceFirstChar(Char::uppercaseChar)}" to it.code }
            }
    }

    /**
     * The [room] at a side of a layer that has less than it needs, and the [code] that reads it.
     */
    private class Limit(val room: Double, val code: PenpotCode)

    /** The defaults of [Token.Size], [Token.SpaceX] and [Token.SpaceY]. */
    private const val Size: Double = 48.0
    private const val SpaceX: Double = 12.0
    private const val SpaceY: Double = 8.0
    private const val Gap: Double = 4.0

    /** The file of the effects, whose names start with [prefix], with the values of [tokens]. */
    fun file(prefix: String, packageName: String, tokens: (Token) -> String?): PenpotGeneratedFile {
        val values: String =
            Token.entries.joinToString("\n") { token ->
                "\n    val ${token.name.decapitalized()}: ${token.type}\n" +
                    "        @Composable get() = ${tokens(token) ?: token.value}"
            }
        val code: String =
            code(values)
                .changing("DesignClick", "${prefix}Click")
                .changing("designClick", click(prefix))
                .changing("designRise", rise(prefix))
        val content: String = buildString {
            appendLine(
                "// Generated by the Penpot Gradle plugin for the clicks of the Penpot components. " +
                    "Do not edit it."
            )
            appendLine()
            if (packageName.isNotBlank()) {
                appendLine("package $packageName")
                appendLine()
            }
            Imports.forEach { appendLine("import $it") }
            appendLine()
            append(code)
        }
        return PenpotGeneratedFile("${prefix}ClickEffects.kt", content)
    }

    private fun String.decapitalized(): String = replaceFirstChar(Char::lowercaseChar)

    private val Imports: List<String> =
        listOf(
            "androidx.compose.animation.core.Animatable",
            "androidx.compose.animation.core.LinearOutSlowInEasing",
            "androidx.compose.animation.core.animateFloatAsState",
            "androidx.compose.animation.core.tween",
            "androidx.compose.foundation.Indication",
            "androidx.compose.foundation.IndicationNodeFactory",
            "androidx.compose.foundation.gestures.awaitEachGesture",
            "androidx.compose.foundation.gestures.awaitFirstDown",
            "androidx.compose.foundation.gestures.waitForUpOrCancellation",
            "androidx.compose.foundation.indication",
            "androidx.compose.foundation.interaction.FocusInteraction",
            "androidx.compose.foundation.interaction.HoverInteraction",
            "androidx.compose.foundation.interaction.InteractionSource",
            "androidx.compose.foundation.interaction.PressInteraction",
            "androidx.compose.foundation.interaction.collectIsHoveredAsState",
            "androidx.compose.foundation.interaction.collectIsPressedAsState",
            "androidx.compose.foundation.shape.CornerBasedShape",
            "androidx.compose.foundation.shape.RoundedCornerShape",
            "androidx.compose.runtime.Composable",
            "androidx.compose.runtime.Stable",
            "androidx.compose.runtime.derivedStateOf",
            "androidx.compose.runtime.getValue",
            "androidx.compose.runtime.mutableStateListOf",
            "androidx.compose.runtime.mutableStateOf",
            "androidx.compose.runtime.remember",
            "androidx.compose.runtime.setValue",
            "androidx.compose.runtime.snapshotFlow",
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.draw.dropShadow",
            "androidx.compose.ui.focus.focusProperties",
            "androidx.compose.ui.geometry.CornerRadius",
            "androidx.compose.ui.geometry.Offset",
            "androidx.compose.ui.geometry.Rect",
            "androidx.compose.ui.geometry.RoundRect",
            "androidx.compose.ui.geometry.Size",
            "androidx.compose.ui.graphics.Brush",
            "androidx.compose.ui.graphics.Color",
            "androidx.compose.ui.graphics.Outline",
            "androidx.compose.ui.graphics.Path",
            "androidx.compose.ui.graphics.RectangleShape",
            "androidx.compose.ui.graphics.Shape",
            "androidx.compose.ui.graphics.addOutline",
            "androidx.compose.ui.graphics.compositeOver",
            "androidx.compose.ui.graphics.drawOutline",
            "androidx.compose.ui.graphics.drawscope.ContentDrawScope",
            "androidx.compose.ui.graphics.drawscope.DrawScope",
            "androidx.compose.ui.graphics.drawscope.Stroke",
            "androidx.compose.ui.graphics.drawscope.clipPath",
            "androidx.compose.ui.graphics.drawscope.translate",
            "androidx.compose.ui.graphics.luminance",
            "androidx.compose.ui.graphics.shadow.Shadow",
            "androidx.compose.ui.input.pointer.PointerEvent",
            "androidx.compose.ui.input.pointer.pointerInput",
            "androidx.compose.ui.input.pointer.PointerEventPass",
            "androidx.compose.ui.input.pointer.PointerIcon",
            "androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed",
            "androidx.compose.ui.input.pointer.pointerHoverIcon",
            "androidx.compose.ui.layout.boundsInWindow",
            "androidx.compose.ui.layout.findRootCoordinates",
            "androidx.compose.ui.layout.IntrinsicMeasurable",
            "androidx.compose.ui.layout.LayoutCoordinates",
            "androidx.compose.ui.layout.IntrinsicMeasureScope",
            "androidx.compose.ui.layout.Measurable",
            "androidx.compose.ui.layout.MeasureResult",
            "androidx.compose.ui.layout.MeasureScope",
            "androidx.compose.ui.node.DelegatableNode",
            "androidx.compose.ui.node.DrawModifierNode",
            "androidx.compose.ui.node.LayoutModifierNode",
            "androidx.compose.ui.node.ModifierNodeElement",
            "androidx.compose.ui.node.PointerInputModifierNode",
            "androidx.compose.ui.node.TraversableNode",
            "androidx.compose.ui.node.findNearestAncestor",
            "androidx.compose.ui.node.requireLayoutCoordinates",
            "androidx.compose.ui.node.traverseAncestors",
            "androidx.compose.ui.unit.Constraints",
            "androidx.compose.ui.unit.Density",
            "androidx.compose.ui.unit.Dp",
            "androidx.compose.ui.unit.DpOffset",
            "androidx.compose.ui.unit.IntSize",
            "androidx.compose.ui.unit.LayoutDirection",
            "androidx.compose.ui.unit.dp",
            "androidx.compose.ui.zIndex",
            "kotlin.math.max",
            "kotlin.math.min",
            "kotlin.math.roundToInt",
            "kotlinx.coroutines.CoroutineScope",
            "kotlinx.coroutines.Job",
            "kotlinx.coroutines.launch",
        )

    /** The code with the names of [file] still to change: they are in most of its lines. */
    private fun code(values: String): String =
        clickEffectsApiCode(values) + PenpotClickEffectsNodesCode + PenpotClickEffectsDrawingCode
}
