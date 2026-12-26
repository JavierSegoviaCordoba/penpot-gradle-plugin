package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A component of the group of the icons or the images, with the drawings of its variants. */
internal data class PenpotDrawnComponent(val name: String, val drawings: List<PenpotDrawing>) {

    /**
     * The colors that the theme paints all of its [drawings] with, if they are masks: the variants
     * of a mask, as the sizes of a QR code, have one parameter, which is painted once. The ones
     * with other colors are drawn with their own.
     */
    val mask: PenpotMask? = drawings.map { it.mask }.distinct().singleOrNull()
}

/** The icons and the images of a Penpot file. */
internal data class PenpotDrawings(
    val icons: List<PenpotDrawnComponent> = emptyList(),
    val images: List<PenpotDrawnComponent> = emptyList(),
)

/**
 * The drawing of one or several [variants], each one with its properties in Penpot's order, of
 * [width] by [height]. The variants of an icon that only change its color have one drawing.
 */
internal data class PenpotDrawing(
    val variants: List<Map<String, String>>,
    val annotation: String?,
    val width: Double,
    val height: Double,
    /** From the bottom to the top. */
    val layers: List<PenpotDrawingLayer>,
    /** What is drawn in Penpot and an `ImageVector` can't draw, with what to do. */
    val unsupported: List<String>,
    /** The marks that the build declares, which an icon or an image can't have. */
    val customMarks: Set<String> = emptySet(),
) {
    val marks: PenpotMarks = PenpotMarks(annotation, customMarks)

    /** The colors of its fills and strokes; an icon of one color has none, as it is tinted. */
    val colors: List<String> = layers.flatMap { it.colors }.distinct()

    /** The layers that a [mask] draws: the board, its fill and its stroke, are the theme's. */
    val maskLayers: List<PenpotDrawingLayer> = layers.filterNot {
        it is PenpotDrawnPath && it.isRoot
    }

    /**
     * The colors of a drawing whose layers inside its board have one color token, over the fill and
     * the stroke of the board, if they have tokens too, as a QR code: the theme paints it, so its
     * picture is a mask. Null if a paint has no token, a gradient or an opacity, or the layers have
     * several tokens, as a logo of several colors or an illustration.
     */
    val mask: PenpotMask? = mask()

    private fun mask(): PenpotMask? {
        if (unsupported.isNotEmpty()) return null
        val board: List<PenpotDrawnPath> =
            layers.filterIsInstance<PenpotDrawnPath>().filter { it.isRoot }
        val content: List<PenpotPaint> = maskLayers.flatMap { it.paints }
        val fills: List<PenpotPaint> = board.mapNotNull { it.fill }
        val strokes: List<PenpotDrawnStroke> = board.mapNotNull { it.stroke }
        val paints: List<PenpotPaint> = content + fills + strokes.map { it.paint }
        val isThemed: Boolean = paints.all {
            it.token != null && it.gradient == null && it.opacity == 1.0
        }
        if (content.isEmpty() || !isThemed || fills.size > 1 || strokes.size > 1) return null
        val color: String = content.mapNotNull { it.token }.distinct().singleOrNull() ?: return null
        return PenpotMask(color, fills.singleOrNull()?.token, strokes.singleOrNull())
    }
}

/**
 * The [color] token of the layers of a drawing that is a mask, and the tokens of the fill of its
 * board, its [background], and of its [border].
 */
internal data class PenpotMask(
    val color: String,
    val background: String?,
    val border: PenpotDrawnStroke?,
)

internal sealed interface PenpotDrawingLayer {
    val colors: List<String>
    val paints: List<PenpotPaint>
}

/** A path with its SVG [data]; [isRoot] if it is the fill or the stroke of the board. */
internal data class PenpotDrawnPath(
    val data: String,
    val isEvenOdd: Boolean,
    val fill: PenpotPaint?,
    val stroke: PenpotDrawnStroke?,
    val isRoot: Boolean = false,
) : PenpotDrawingLayer {
    override val colors: List<String> = fill?.colors.orEmpty() + stroke?.paint?.colors.orEmpty()
    override val paints: List<PenpotPaint> = listOfNotNull(fill, stroke?.paint)
}

/** The [layers] inside the path [data], as the ones of a board that clips its content. */
internal data class PenpotDrawnClip(val data: String, val layers: List<PenpotDrawingLayer>) :
    PenpotDrawingLayer {
    override val colors: List<String> = layers.flatMap { it.colors }
    override val paints: List<PenpotPaint> = layers.flatMap { it.paints }
}

internal data class PenpotDrawnStroke(
    val paint: PenpotPaint,
    val width: Double,
    /** `round`, `square`, or null without a cap. */
    val cap: String?,
    /** `round`, `bevel`, or null for a miter. */
    val join: String?,
    val miter: Double?,
    /** The token of the [width], of the stroke of a board. */
    val widthToken: String? = null,
)

/**
 * How a path is painted: with a [color], a [gradient], or, without any, the color of an icon. The
 * color of an image can have a [token] too.
 */
internal data class PenpotPaint(
    val color: String?,
    val gradient: PenpotDrawnGradient?,
    val opacity: Double,
    val token: String? = null,
) {
    val colors: List<String>
        get() = listOfNotNull(color) + gradient?.stops.orEmpty().map { it.color }
}

/** A gradient in the units of the drawing, from a point to another, or from its center. */
internal data class PenpotDrawnGradient(
    val isRadial: Boolean,
    val startX: Double,
    val startY: Double,
    val endX: Double,
    val endY: Double,
    val radius: Double,
    val stops: List<PenpotDrawnStop>,
)

internal data class PenpotDrawnStop(val offset: Double, val color: String, val opacity: Double)

/**
 * The stops as Compose and Android need them to paint the gradient of Penpot. Between two stops
 * with another color and another opacity, Penpot mixes the colors as they are, and they mix them by
 * their opacity, which gives more of the opaque one: some stops between them keep the mix of
 * Penpot.
 */
internal fun List<PenpotDrawnStop>.painted(): List<PenpotDrawnStop> =
    flatMapIndexed { index, stop ->
        val next: PenpotDrawnStop? = getOrNull(index + 1)
        if (next == null || next.color == stop.color || next.opacity == stop.opacity) {
            listOf(stop)
        } else {
            List(MixedStops) { step ->
                val share: Double = step.toDouble() / MixedStops
                PenpotDrawnStop(
                    offset = stop.offset + (next.offset - stop.offset) * share,
                    color = mix(stop.color, next.color, share),
                    opacity = stop.opacity + (next.opacity - stop.opacity) * share,
                )
            }
        }
    }

/** The color at a [share] of the way from the hexadecimal [start] to [end]. */
private fun mix(start: String, end: String, share: Double): String =
    listOf(1, 3, 5).joinToString(separator = "", prefix = "#") { at ->
        val from: Int = start.substring(at, at + 2).toInt(16)
        val to: Int = end.substring(at, at + 2).toInt(16)
        (from + (to - from) * share).roundToInt().toString(16).padStart(2, '0')
    }

private const val MixedStops: Int = 8

/** The drawings in the JSON of the components: how they are written and read. */
internal object PenpotDrawingsJson {

    fun write(drawing: PenpotDrawing): JsonObject =
        JsonObject(
            buildMap {
                // A list keeps the order of the properties in Penpot
                val variants: List<JsonArray> =
                    drawing.variants.map { properties ->
                        JsonArray(
                            properties.map { (name, value) ->
                                JsonObject(
                                    mapOf(
                                        "name" to JsonPrimitive(name),
                                        "value" to JsonPrimitive(value),
                                    )
                                )
                            }
                        )
                    }
                put("variants", JsonArray(variants))
                drawing.annotation?.let { put("annotation", JsonPrimitive(it)) }
                put("width", JsonPrimitive(drawing.width))
                put("height", JsonPrimitive(drawing.height))
                put("layers", JsonArray(drawing.layers.map(::write)))
                if (drawing.unsupported.isNotEmpty()) {
                    put("unsupported", JsonArray(drawing.unsupported.map(::JsonPrimitive)))
                }
            }
        )

    private fun write(layer: PenpotDrawingLayer): JsonObject =
        JsonObject(
            buildMap {
                when (layer) {
                    is PenpotDrawnClip -> {
                        put("clip", JsonPrimitive(layer.data))
                        put("layers", JsonArray(layer.layers.map(::write)))
                    }
                    is PenpotDrawnPath -> {
                        put("path", JsonPrimitive(layer.data))
                        if (layer.isEvenOdd) put("evenOdd", JsonPrimitive(true))
                        layer.fill?.let { put("fill", JsonObject(write(it))) }
                        layer.stroke?.let { put("stroke", write(it)) }
                        if (layer.isRoot) put("root", JsonPrimitive(true))
                    }
                }
            }
        )

    private fun write(stroke: PenpotDrawnStroke): JsonObject =
        JsonObject(
            buildMap {
                putAll(write(stroke.paint))
                put("width", JsonPrimitive(stroke.width))
                stroke.cap?.let { put("cap", JsonPrimitive(it)) }
                stroke.join?.let { put("join", JsonPrimitive(it)) }
                stroke.miter?.let { put("miter", JsonPrimitive(it)) }
                stroke.widthToken?.let { put("widthToken", JsonPrimitive(it)) }
            }
        )

    private fun write(paint: PenpotPaint): Map<String, JsonElement> = buildMap {
        paint.color?.let { put("color", JsonPrimitive(it)) }
        if (paint.opacity != 1.0) put("opacity", JsonPrimitive(paint.opacity))
        paint.gradient?.let { put("gradient", write(it)) }
        paint.token?.let { put("token", JsonPrimitive(it)) }
    }

    private fun write(gradient: PenpotDrawnGradient): JsonObject =
        JsonObject(
            buildMap {
                put("type", JsonPrimitive(if (gradient.isRadial) "radial" else "linear"))
                put("startX", JsonPrimitive(gradient.startX))
                put("startY", JsonPrimitive(gradient.startY))
                if (gradient.isRadial) {
                    put("radius", JsonPrimitive(gradient.radius))
                } else {
                    put("endX", JsonPrimitive(gradient.endX))
                    put("endY", JsonPrimitive(gradient.endY))
                }
                val stops: List<JsonObject> =
                    gradient.stops.map { stop ->
                        JsonObject(
                            buildMap {
                                put("offset", JsonPrimitive(stop.offset))
                                put("color", JsonPrimitive(stop.color))
                                if (stop.opacity != 1.0) put("opacity", JsonPrimitive(stop.opacity))
                            }
                        )
                    }
                put("stops", JsonArray(stops))
            }
        )

    fun read(json: JsonObject, customMarks: Set<String>): PenpotDrawing =
        PenpotDrawing(
            variants =
                json.array("variants").filterIsInstance<JsonArray>().map { properties ->
                    properties.filterIsInstance<JsonObject>().associate {
                        it.string("name").orEmpty() to it.string("value").orEmpty()
                    }
                },
            annotation = json.string("annotation"),
            width = json.double("width") ?: 0.0,
            height = json.double("height") ?: 0.0,
            layers = json.objects("layers").map(::readLayer),
            unsupported = json.strings("unsupported"),
            customMarks = customMarks,
        )

    private fun readLayer(json: JsonObject): PenpotDrawingLayer {
        val clip: String? = json.string("clip")
        if (clip != null) return PenpotDrawnClip(clip, json.objects("layers").map(::readLayer))
        return PenpotDrawnPath(
            data = json.string("path").orEmpty(),
            isEvenOdd = json.isTrue("evenOdd"),
            fill = (json["fill"] as? JsonObject)?.let(::readPaint),
            stroke = (json["stroke"] as? JsonObject)?.let(::readStroke),
            isRoot = json.isTrue("root"),
        )
    }

    private fun readStroke(json: JsonObject): PenpotDrawnStroke =
        PenpotDrawnStroke(
            paint = readPaint(json),
            width = json.double("width") ?: 1.0,
            cap = json.string("cap"),
            join = json.string("join"),
            miter = json.double("miter"),
            widthToken = json.string("widthToken"),
        )

    private fun readPaint(json: JsonObject): PenpotPaint =
        PenpotPaint(
            color = json.string("color"),
            gradient = (json["gradient"] as? JsonObject)?.let(::readGradient),
            opacity = json.double("opacity") ?: 1.0,
            token = json.string("token"),
        )

    private fun readGradient(json: JsonObject): PenpotDrawnGradient =
        PenpotDrawnGradient(
            isRadial = json.string("type") == "radial",
            startX = json.double("startX") ?: 0.0,
            startY = json.double("startY") ?: 0.0,
            endX = json.double("endX") ?: 0.0,
            endY = json.double("endY") ?: 0.0,
            radius = json.double("radius") ?: 0.0,
            stops =
                json.objects("stops").map { stop ->
                    PenpotDrawnStop(
                        offset = stop.double("offset") ?: 0.0,
                        color = stop.string("color").orEmpty(),
                        opacity = stop.double("opacity") ?: 1.0,
                    )
                },
        )
}
