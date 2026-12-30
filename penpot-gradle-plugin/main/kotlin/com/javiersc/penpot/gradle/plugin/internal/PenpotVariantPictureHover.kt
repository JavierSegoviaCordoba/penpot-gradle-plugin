package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.abs
import kotlin.math.roundToInt

/** What the picture of [shape] does under the pointer, or null if nothing. */
internal fun PenpotVariantWriter.pictureHover(shape: PenpotShape): Call? {
    val hover: List<PenpotPictureHover> =
        when {
            shape === variant.root -> writing.marks.pictureHover
            shape.component != null -> PenpotMarks.ofCopy(shape.copyMarks).pictureHover
            else -> PenpotMarks.ofLayer(shape.layerMarks).pictureHover
        }
    if (hover.isEmpty()) return null
    writing.sharedFiles += PenpotSharedFile.HoverAreas
    return Call(
        function = PenpotHoverAreas.picture(generator.themePrefix),
        arguments =
            listOf(
                Arg("shines", "${PenpotPictureHover.Shine in hover}"),
                Arg("zooms", "${PenpotPictureHover.Zoom in hover}"),
            ),
    )
}

/**
 * The [call] of a copy of a component, [shape], which does what its own marks say under the
 * pointer, inside its corners.
 */
internal fun PenpotVariantWriter.hoveredCopy(shape: PenpotShape, call: Call): Call {
    if (shape.component == null || shape === variant.root) return call
    val hover: Call = pictureHover(shape) ?: return call
    // A copy of a drawing has it already
    if (call.modifiers.any { it.function == hover.function }) return call
    val clip: Call? = shapeOf(shape)?.let { Call("clip", listOf(Arg(null, it))) }
    if (clip != null) writing.imports += "androidx.compose.ui.draw.clip"
    return call.copy(modifiers = call.modifiers + listOfNotNull(clip, hover))
}

/** The [root] of a component with a `hover` variant, which its pictures react in all of. */
internal fun PenpotVariantWriter.hoverArea(root: Call): Call {
    if (hoverState == null) return root
    val source: String =
        "clickSource".takeIf { it in clickSources } ?: "hoverSource".also { clickSources[it] = "" }
    writing.sharedFiles += PenpotSharedFile.HoverAreas
    val area =
        Call(
            function = PenpotHoverAreas.area(generator.themePrefix),
            arguments = listOf(Arg(null, source)),
        )
    // Before the modifiers of a picture, which look for it
    return root.copy(modifiers = listOf(area) + root.modifiers)
}

/** The modifiers that give a layer its size, which a lift goes after. */
private val SizeModifiers: Set<String> =
    setOf("padding", "size", "width", "height", "heightIn", "widthIn", "fillMaxWidth", "weight")

/**
 * The [call] of [shape], which goes up and grows under the pointer if the `hover` variant draws it
 * out of its layout, as an absolute layer, somewhere else.
 */
internal fun PenpotVariantWriter.lifted(shape: PenpotShape, call: Call): Call {
    val state: PenpotDrawnStates.State = hoverState ?: return call
    if (shape === variant.root) return call
    val (default: PenpotShape, drawn: PenpotShape) = state.layers(layerNames) ?: return call
    val parents: PenpotDrawnStates.State.Parents? =
        state.layers(layerNames.dropLast(1))?.let { (at, over) ->
            PenpotDrawnStates.State.Parents(at, over)
        }
    if (!state.isLifted(default, drawn, parents)) return call
    val left: Double = drawn.x - state.drawn.x - (default.x - state.default.x)
    if (abs(left) > Tolerance || abs(drawn.width - default.width) > Tolerance) {
        problem(
            PenpotComponentRule.Variants,
            "the variant ${state.label} moves ${shape.what()} sideways or changes its width: " +
                "under the pointer it only goes up or down and changes its height",
        )
        return call
    }
    val up: Double = default.y - state.default.y - (drawn.y - state.drawn.y)
    val down: Double = drawn.height - default.height - up
    val source: String = if (writing.marks.clickable != null) "clickSource" else "hoverSource"
    writing.imports += "androidx.compose.ui.unit.dp"
    writing.sharedFiles += PenpotSharedFile.HoverAreas
    val lift =
        Call(
            function = PenpotHoverAreas.lift(generator.themePrefix),
            arguments = listOf(Arg(null, source), Arg("up", dps(up)), Arg("down", dps(down))),
        )
    val index: Int = call.modifiers.indexOfLast { it.function in SizeModifiers } + 1
    return call.copy(modifiers = call.modifiers.take(index) + lift + call.modifiers.drop(index))
}

private const val Tolerance: Double = 0.5

private fun dps(value: Double): String {
    val rounded: Int = value.roundToInt()
    return if (rounded < 0) "($rounded).dp" else "$rounded.dp"
}
