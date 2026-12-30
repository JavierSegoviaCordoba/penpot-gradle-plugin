package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * A board of a screen of the design, as the reference image of its generated screen: its size, and
 * the heights of the system bars that it draws, the status bar at its top and the navigation bar at
 * its bottom, which the generated screen leaves to the system. Both images have those bars painted
 * with [PenpotScreenReferences.MaskColor], so only the screen is compared.
 */
internal data class PenpotScreenBoard(
    val screen: String,
    val width: String,
    val boardWidth: Double,
    val boardHeight: Double,
    /** The height of the status bar at the top of the board, 0 without one. */
    val statusBar: Int,
    /** The height of the navigation bar at the bottom of the board, 0 without one. */
    val navigationBar: Int,
    /**
     * Which of its text fields, from 0, is drawn with the focus, as the code with its `active`
     * cell, null without one: only a field with the focus is drawn so.
     */
    val focusedField: Int? = null,
    /** If that field is a code, whose next cell has the cursor in the design. */
    val drawsCursor: Boolean = false,
    /** The color of the glows of its pictures, null if it is the one of their components. */
    val glow: String? = null,
) {
    /**
     * The composable of the screen, as `SettingsProfileScreen` for `Settings · Profile`, or of the
     * overlay, as `ShareOverlay` for `Share (dialog)`.
     */
    val function: String = PenpotScreenReferences.function(screen)

    /** The size of the image of the board drawn at [scale], in pixels. */
    fun pixels(scale: Double): Pair<Int, Int> =
        PenpotScreenReferences.pixels(boardWidth, scale) to
            PenpotScreenReferences.pixels(boardHeight, scale)
}

/**
 * The references of the screens: the images of their boards, which a screenshot test compares the
 * generated screens with, drawn as `PenpotScreenReference` draws a sample.
 *
 * TODO: https://github.com/penpot/penpot/issues/10008 export the references with a task once the
 *   Penpot exporter accepts access tokens: today it only renders with a session of the workspace.
 */
internal object PenpotScreenReferences {

    /** The opaque magenta that covers the system bars in both images. */
    const val MaskColor: Int = 0xFFFF00FF.toInt()

    /** The scales of the images by width: the density of a phone, and the one of a desktop. */
    val DefaultScales: Map<String, Double> = mapOf("narrow" to 2.0, "wide" to 1.0)

    /** The composable of the board of the screen [screen], as the screen generator names it. */
    fun function(screen: String): String =
        PenpotOverlayKind.function(PenpotOverlayKind.screen(screen))

    fun pixels(size: Double, scale: Double): Int = (size * scale).roundToInt()

    /** The file of the reference image of [board], relative to the references directory. */
    fun path(width: String, function: String): String = "$width/$function.png"

    /** The boards of the JSON of the screens. */
    fun boards(screensJson: String): List<PenpotScreenBoard> =
        (Json.parseToJsonElement(screensJson) as JsonObject).objects("screens").map { screen ->
            val root: JsonObject = screen.child("root") ?: JsonObject(emptyMap())
            PenpotScreenBoard(
                screen = screen.string("screen").orEmpty(),
                width = screen.string("width").orEmpty(),
                boardWidth = root.double("width") ?: 0.0,
                boardHeight = root.double("height") ?: 0.0,
                statusBar = barHeight(root, PenpotSystemBar.Status),
                navigationBar = barHeight(root, PenpotSystemBar.Navigation),
                focusedField = focusedField(root),
                drawsCursor = fields(root).firstOrNull(::isFocused)?.let(::hasActiveCell) == true,
                glow = PenpotPictureGlow.designColors(root).singleOrNull(),
            )
        }

    /** What the copy [layer] of a screen is, over what its component is. Nothing for the others. */
    fun facts(layer: JsonObject): PenpotFacts =
        layer.child("copy")?.let { layer.facts.over(it.facts) } ?: PenpotFacts.None

    /** Which of the visible fields of the board [root], from 0, is drawn with the focus. */
    fun focusedField(root: JsonObject): Int? =
        fields(root).indexOfFirst(::isFocused).takeIf { it >= 0 }

    /** The visible copies of a component that is a field, the outermost ones. */
    private fun fields(layer: JsonObject): List<JsonObject> =
        when {
            layer.flag("hidden") == true -> emptyList()
            facts(layer).textField != null -> listOf(layer)
            else -> layer.objects("children").flatMap(::fields)
        }

    /** If the variant of [layer], or the one of a copy inside it, is the one with the focus. */
    private fun isFocused(layer: JsonObject): Boolean {
        if (layer.flag("hidden") == true) return false
        val copy: JsonObject? = layer.child("copy")
        val properties: JsonObject? = copy?.child("properties")
        val focused: PenpotStateVariant? = copy?.facts?.focused?.variant
        return properties?.keys.orEmpty().any { property ->
            val value: String? = properties?.string(property)?.trim()
            if (focused == null) value?.lowercase() in FocusedValues
            else focused.property == property && focused.drawn == value
        } || layer.objects("children").any(::isFocused)
    }

    /** If [layer] or a copy inside it is the cell of a code that is next. */
    private fun hasActiveCell(layer: JsonObject): Boolean {
        val properties: JsonObject? = layer.child("copy")?.child("properties")
        return properties?.keys.orEmpty().any {
            properties?.string(it)?.trim()?.lowercase() == ActiveCell
        } || layer.objects("children").any(::hasActiveCell)
    }

    private const val ActiveCell: String = "active"

    /** The variant of a field with the focus, and the one of the cell of a code that is next. */
    private val FocusedValues: Set<String> = setOf("focused", ActiveCell)

    /** The height of the first copy of [layer] that is the [bar] of the system, 0 if none is. */
    private fun barHeight(layer: JsonObject, bar: PenpotSystemBar): Int {
        if (facts(layer).systemBar == bar) return (layer.double("height") ?: 0.0).roundToInt()
        return layer.objects("children").firstNotNullOfOrNull { child ->
            barHeight(child, bar).takeIf { it > 0 }
        } ?: 0
    }
}
