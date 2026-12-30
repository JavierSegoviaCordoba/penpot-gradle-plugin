package com.javiersc.penpot.gradle.plugin.internal

import java.time.Month
import kotlinx.serialization.json.JsonObject

/**
 * The style that a copy gives to a [layer] of the component of [api], as its color, null if it is
 * the one of the component: one without a token is reported in [overridden].
 */
internal fun PenpotScreenWriter.layerStyle(
    layer: JsonObject?,
    api: PenpotComponentApi,
    parameter: PenpotComponentParameter,
): String? {
    if (layer == null || layer.flag("hidden") == true) return null
    val style: PenpotLayerStyle = parameter.layerStyle ?: return null
    if (style == PenpotLayerStyle.Color && isIcon(layer)) return iconColor(layer, api)
    val main: JsonObject? = mainLayer(api, layer.string("name").orEmpty())
    val isMonth: Boolean = api.calendar?.view == PenpotCalendarView.Month
    if (PenpotLayerStyles.changes(layer, main, isMonth)[style] != true) return null
    return style(layer, style)
}

internal fun PenpotScreenWriter.isIcon(layer: JsonObject): Boolean =
    layer.child("copy")?.string("group") == PenpotComponents.DefaultIconsGroup

/** The color of the drawing of an [icon] that isn't the one of all the variants of its main. */
internal fun PenpotScreenWriter.iconColor(icon: JsonObject, api: PenpotComponentApi): String? {
    val name: String = icon.string("name").orEmpty()
    val own: String = PenpotScreenDrawings.colors(icon).singleOrNull() ?: return null
    val isDesigned: Boolean =
        generator.mains[api.penpotName]
            .orEmpty()
            .mapNotNull { findLayer(it, name) }
            .all { PenpotScreenDrawings.colors(it).singleOrNull() == own }
    return if (isDesigned) null else token(own, "the color of the icon `$name`")
}

/** The code of the [style] of a [node], from its tokens. */
internal fun PenpotScreenWriter.style(node: JsonObject, style: PenpotLayerStyle): String? {
    val tokens: JsonObject = node.child("appliedTokens").orEmptyObject()
    val what = "the ${style.description} of `${node.string("name").orEmpty()}`"
    fun none(): String = "0.dp".also { imports += "androidx.compose.ui.unit.dp" }
    return when (style) {
        PenpotLayerStyle.Width,
        PenpotLayerStyle.Height ->
            PenpotLayerStyles.sizeToken(node, style == PenpotLayerStyle.Width)?.let {
                token(it, what)
            }
        PenpotLayerStyle.Padding -> paddingValues(node)
        PenpotLayerStyle.Spacing ->
            tokens.string(PenpotLayerStyles.gapKey(node))?.let { token(it, what) } ?: none()
        PenpotLayerStyle.Shape ->
            shape(node)
                ?: "RectangleShape"
                    .also {
                        imports += "androidx.compose.ui.graphics.RectangleShape"
                    }
        PenpotLayerStyle.Color ->
            if ((node.double("fills") ?: 0.0) == 0.0 && tokens.string("fill") == null) {
                imports += "androidx.compose.ui.graphics.Color"
                "Color.Transparent"
            } else {
                tokens.string("fill")?.let { token(it, what) }
            }
        PenpotLayerStyle.Border -> {
            imports += "androidx.compose.foundation.BorderStroke"
            if ((node.double("strokes") ?: 0.0) == 0.0) {
                imports += "androidx.compose.ui.graphics.Color"
                return "BorderStroke(${none()}, Color.Transparent)"
            }
            val width: String =
                PenpotLayerStyles.strokeWidth(node)?.let { token(it, what) } ?: return null
            val color: String = tokens.string("strokeColor")?.let { token(it, what) } ?: return null
            "BorderStroke($width, $color)"
        }
        PenpotLayerStyle.Text ->
            tokens
                .string("typography")
                ?.let { token(it, what) }
                ?.let { text ->
                    textAlign(node)?.let { "$text.copy(textAlign = $it)" } ?: text
                }
        PenpotLayerStyle.Glow -> {
            val shadows: List<PenpotShadow> =
                node.objects(PenpotPictureGlow.ShadowsKey).map(::PenpotShadow)
            imports += "androidx.compose.ui.graphics.shadow.Shadow"
            imports += shadows.flatMap(PenpotPictureGlow::shadowImports)
            shadows.joinToString(prefix = "listOf(", postfix = ")") {
                PenpotPictureGlow.shadow(it)
            }
        }
        PenpotLayerStyle.Stroke -> null
    }
}

/**
 * The shape of a copy whose radius tokens aren't the ones of its variant, as a cover without
 * rounding where the board around it rounds the corners; null if they are the same.
 */
internal fun PenpotScreenWriter.cornersOverride(
    node: JsonObject,
    api: PenpotComponentApi,
): String? {
    fun radii(shape: JsonObject): List<String?> = RadiusCorners.map { (key, _) ->
        shape.child("appliedTokens")?.string(key)
    }
    val own: List<String?> = radii(node)
    if (own.all { it == null }) return null
    val variant: JsonObject = variantOf(node, api) ?: return null
    if (radii(variant) == own) return null
    return shape(node)
}

/**
 * The color of a copy whose fill token isn't the one of its variant, as a row with the background
 * color over a surface; null if it is the same, or the copy has no fill token.
 */
internal fun PenpotScreenWriter.fillOverride(node: JsonObject, api: PenpotComponentApi): String? {
    fun fill(shape: JsonObject): String? = shape.child("appliedTokens")?.string("fill")
    val own: String = fill(node) ?: return null
    val variant: JsonObject = variantOf(node, api) ?: return null
    if (fill(variant) == own) return null
    return token(own, "the fill of `${node.string("name").orEmpty()}`")
}

/** The variant of [api] that the copy [node] draws, or its only one. */
private fun PenpotScreenWriter.variantOf(node: JsonObject, api: PenpotComponentApi): JsonObject? =
    node.child("copy")?.let(::mainOf) ?: generator.mains[api.penpotName].orEmpty().singleOrNull()

/** The layers of a copy, also inside its copies, whose main isn't in the library. */
internal fun PenpotScreenWriter.unresolved(node: JsonObject): List<String> =
    node.objects("children").flatMap { child ->
        listOfNotNull(child.string("layerName") ?: child.string("name")).filter {
            child.flag("unresolved") == true
        } + unresolved(child)
    }

/**
 * If a copy, as [node], shows a layer that its [main] doesn't have any more. One that was made
 * again in the library has the same name, type and board there, and is that one.
 */
internal fun PenpotScreenWriter.lacksDrawn(node: JsonObject, main: JsonObject?): Boolean =
    node
        .objects("children")
        .filter { it.flag("hidden") != true }
        .any { child ->
            val again: JsonObject? =
                main?.objects("children").orEmpty().firstOrNull {
                    it.string("name") == child.string("name") &&
                        it.string("type") == child.string("type")
                }
            child.flag("unresolved") == true && again == null ||
                lacksDrawn(child, child.child("copy")?.let(::mainOf) ?: again)
        }

/**
 * If a board of the screen, of any width, has copies of the component of [api] drawn smaller, as
 * the months of a phone: all of its boards are one calendar.
 */
internal fun PenpotScreenWriter.hasScaledCopies(api: PenpotComponentApi): Boolean {
    fun has(node: JsonObject): Boolean {
        val copy: JsonObject? = node.child("copy")
        return (copy?.string("component") == api.penpotName &&
            api.states?.isScaled { copy.child("properties")?.string(it) } == true) ||
            node.objects("children").any(::has)
    }
    return generator.root
        .objects("screens")
        .filter { PenpotOverlayKind.screen(it.string("screen").orEmpty()) == name }
        .any { board -> board.child("root")?.let(::has) ?: has(board) }
}

/** If the design draws the [copy] of a field with an error. */
internal fun PenpotScreenWriter.hasError(api: PenpotComponentApi, copy: JsonObject): Boolean =
    api.states?.hasError { copy.child("properties")?.string(it) } == true

/** If the text of [parameter] is where the [copy], drawn with an error, says it. */
internal fun PenpotScreenWriter.isErrorText(
    api: PenpotComponentApi,
    copy: JsonObject,
    parameter: PenpotComponentParameter,
): Boolean =
    hasError(api, copy) &&
        api.parameters.any {
            it.content == PenpotComponentParameter.Content.Error && it.layer == parameter.layer
        }
