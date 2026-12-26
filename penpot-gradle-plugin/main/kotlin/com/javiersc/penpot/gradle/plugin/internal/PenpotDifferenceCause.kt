package com.javiersc.penpot.gradle.plugin.internal

import java.awt.image.BufferedImage
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlinx.serialization.json.JsonObject

/** A layer of a picture of Penpot, with its box in pixels of the picture. */
internal data class PenpotPictureLayer(
    val name: String,
    val type: String,
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double,
    val text: String? = null,
) {

    /** How a sentence names it. */
    val label: String =
        if (text.isNullOrBlank()) "`$name`"
        else {
            val line: String = text.trim().replace(Regex("\\s+"), " ")
            "the text \"" + (if (line.length > LongText) line.take(LongText) + "…" else line) + "\""
        }

    companion object {
        private const val LongText: Int = 32

        fun of(layer: JsonObject): PenpotPictureLayer =
            PenpotPictureLayer(
                name = layer.string("name").orEmpty(),
                type = layer.string("type").orEmpty(),
                x = layer.double("x") ?: 0.0,
                y = layer.double("y") ?: 0.0,
                width = layer.double("w") ?: 0.0,
                height = layer.double("h") ?: 0.0,
                text = layer.string("text"),
            )
    }
}

/**
 * Says why the picture of the app isn't as the one of Penpot, by measuring the layers where they
 * differ: one that is moved, that has another size or another color, or that isn't there. It only
 * says what it measures: a difference without a clear cause is told as it is.
 */
internal class PenpotDifferenceCause(
    private val penpot: BufferedImage,
    private val app: BufferedImage,
    /** The layers of the picture, from the ones behind to the ones in front. */
    private val layers: List<PenpotPictureLayer>,
) {

    private val width: Int = min(penpot.width, app.width)
    private val height: Int = min(penpot.height, app.height)
    private val first: IntArray = penpot.getRGB(0, 0, width, height, null, 0, width)
    private val second: IntArray = app.getRGB(0, 0, width, height, null, 0, width)

    /** The causes, the one of more pixels first. */
    fun sentences(): List<String> {
        val size: List<String> =
            if (penpot.width == app.width && penpot.height == app.height) emptyList()
            else {
                val sizes =
                    "${app.width} × ${app.height} px and not ${penpot.width} × ${penpot.height}"
                listOf("The whole picture is $sizes")
            }
        val places: List<Area> = areas()
        val found: List<PenpotPictureLayer?> = places.map(::layerOf)
        val byLayer: Map<PenpotPictureLayer?, List<Area>> =
            places.indices.groupBy({ movedFrom(places[it], found[it], found) }, places::get)
        val sentences: List<String> =
            byLayer.entries
                .sortedByDescending { (_, areas) -> areas.sumOf(Area::pixels) }
                .take(MaxCauses)
                .map { (layer, areas) -> sentence(layer, areas.reduce(Area::plus)) }
        val rest: Int = byLayer.size - sentences.size
        return size + sentences + if (rest > 0) listOf("And $rest more layers") else emptyList()
    }

    private fun sentence(layer: PenpotPictureLayer?, place: Area): String {
        val area: Area = layer?.let { areaOf(it, Margin) } ?: grown(place, Margin)
        val label: String =
            (layer?.label ?: "the area at ${place.left}, ${place.top}").replaceFirstChar(
                Char::uppercase
            )
        shift(area)?.let { (x, y) ->
            val sides: List<String> =
                listOfNotNull(
                    x.takeIf { it != 0 }
                        ?.let { "${abs(it)} px to the ${if (it > 0) "right" else "left"}" },
                    y.takeIf { it != 0 }
                        ?.let { "${abs(it)} px ${if (it > 0) "lower" else "higher"}" },
                )
            return "$label is ${sides.joinToString(" and ")}"
        }
        val back: Int = background(first, area)
        val inPenpot: Area? = ink(first, area, back)
        val inApp: Area? = ink(second, area, background(second, area))
        if (inPenpot != null && inApp == null) return "$label isn't drawn in the app"
        if (inPenpot == null && inApp != null) return "$label is only drawn in the app"
        if (inPenpot != null && inApp != null) {
            val wide: Int = inApp.width - inPenpot.width
            val high: Int = inApp.height - inPenpot.height
            val sizes: List<String> =
                listOfNotNull(
                    wide
                        .takeIf { it != 0 }
                        ?.let { "${abs(it)} px ${if (it > 0) "wider" else "narrower"}" },
                    high
                        .takeIf { it != 0 }
                        ?.let { "${abs(it)} px ${if (it > 0) "taller" else "shorter"}" },
                )
            if (sizes.isNotEmpty()) return "$label is ${sizes.joinToString(" and ")}"
        }
        color(area)?.let { (one, other) ->
            return "$label is ${hex(other)} and not ${hex(one)}"
        }
        val unit: String = if (place.pixels == 1) "pixel" else "pixels"
        return "$label is different in ${place.pixels} $unit, at ${place.left}, ${place.top}"
    }

    /** How much what is in [area] is moved in the app, if to move it back makes both equal. */
    private fun shift(area: Area): Pair<Int, Int>? {
        val still: Long = error(area, 0, 0)
        if (still == 0L) return null
        val best: Pair<Int, Int> =
            (-MaxShift..MaxShift)
                .flatMap { y -> (-MaxShift..MaxShift).map { x -> x to y } }
                .minWith(
                    compareBy<Pair<Int, Int>>(
                        { (x, y) -> error(area, x, y) },
                        { (x, y) -> abs(x) + abs(y) },
                    )
                )
        return best.takeIf { (x, y) ->
            (x != 0 || y != 0) && error(area, x, y) < still * ErrorOfShift
        }
    }

    /**
     * The difference in [area], with the app moved back by [x] and [y], as if all were compared.
     */
    private fun error(area: Area, x: Int, y: Int): Long {
        var sum = 0L
        var compared = 0
        for (row in max(area.top, -y)..min(area.bottom, height - 1 - y)) {
            for (column in max(area.left, -x)..min(area.right, width - 1 - x)) {
                sum += distance(first[row * width + column], second[(row + y) * width + column + x])
                compared++
            }
        }
        return if (compared == 0) Long.MAX_VALUE else sum * area.width * area.height / compared
    }

    /**
     * The colors of Penpot and of the app, if all what differs in [area] changes in the same way.
     */
    private fun color(area: Area): Pair<Int, Int>? {
        val pairs: Map<Pair<Int, Int>, Int> =
            indices(area)
                .filter { isDifferent(it) }
                .groupingBy { (first[it] and 0xFFFFFF) to (second[it] and 0xFFFFFF) }
                .eachCount()
        val (colors: Pair<Int, Int>, count: Int) =
            pairs.maxByOrNull { it.value }?.toPair() ?: return null
        return colors.takeIf { count >= pairs.values.sum() * PartOfColor && count >= MinOfColor }
    }

    /** The box of what isn't of the color [back] in [area]. */
    private fun ink(pixels: IntArray, area: Area, back: Int): Area? =
        indices(area)
            .filter { distance(pixels[it], back) > Ink }
            .map { Area(it % width, it / width, it % width, it / width, 1) }
            .reduceOrNull(Area::plus)

    /** The color that is most in the border of [area]. */
    private fun background(pixels: IntArray, area: Area): Int =
        indices(area)
            .filter {
                it % width == area.left ||
                    it % width == area.right ||
                    it / width == area.top ||
                    it / width == area.bottom
            }
            .groupingBy { pixels[it] }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key ?: 0

    private fun indices(area: Area): Sequence<Int> =
        (area.top..area.bottom).asSequence().flatMap { row ->
            (area.left..area.right).asSequence().map { row * width + it }
        }

    /**
     * The layer of [area], which is in [layer]: a layer that is moved leaves a part of the
     * difference out of its box, in the one behind.
     */
    private fun movedFrom(
        area: Area,
        layer: PenpotPictureLayer?,
        different: List<PenpotPictureLayer?>,
    ): PenpotPictureLayer? {
        fun size(layer: PenpotPictureLayer): Double = layer.width * layer.height
        return different
            .filterNotNull()
            .distinct()
            .filter { layer == null || size(it) < size(layer) }
            .filter { areaOf(it, MaxShift).contains(area) }
            .minByOrNull(::size) ?: layer
    }

    /** The smallest layer with all of [area], the one in front if there are several. */
    private fun layerOf(area: Area): PenpotPictureLayer? =
        layers
            .filter { layer ->
                layer.x - Near <= area.left &&
                    layer.y - Near <= area.top &&
                    layer.x + layer.width + Near >= area.right + 1 &&
                    layer.y + layer.height + Near >= area.bottom + 1
            }
            .asReversed()
            .minByOrNull { it.width * it.height }

    private fun areaOf(layer: PenpotPictureLayer, margin: Int): Area =
        grown(
            Area(
                left = floor(layer.x).toInt(),
                top = floor(layer.y).toInt(),
                right = ceil(layer.x + layer.width).toInt() - 1,
                bottom = ceil(layer.y + layer.height).toInt() - 1,
                pixels = 0,
            ),
            margin,
        )

    /** Not an extension: the size of the picture would be read as the one of the area. */
    private fun grown(area: Area, margin: Int): Area =
        area.copy(
            left = (area.left - margin).coerceIn(0, width - 1),
            top = (area.top - margin).coerceIn(0, height - 1),
            right = (area.right + margin).coerceIn(0, width - 1),
            bottom = (area.bottom + margin).coerceIn(0, height - 1),
        )

    /** The places that are different, each one with the pixels that are near. */
    private fun areas(): List<Area> {
        val different = BooleanArray(first.size) { isDifferent(it) }
        val areas: MutableList<Area> = mutableListOf()
        val pending = IntArray(first.size)
        for (start in different.indices) {
            if (!different[start]) continue
            different[start] = false
            pending[0] = start
            var next = 0
            var end = 1
            var area = Area(start % width, start / width, start % width, start / width, 0)
            while (next < end) {
                val index: Int = pending[next++]
                val column: Int = index % width
                val row: Int = index / width
                area += Area(column, row, column, row, 1)
                for (y in max(0, row - Together)..min(height - 1, row + Together)) {
                    for (x in max(0, column - Together)..min(width - 1, column + Together)) {
                        val near: Int = y * width + x
                        if (different[near]) {
                            different[near] = false
                            pending[end++] = near
                        }
                    }
                }
            }
            areas += area
        }
        return areas
    }

    /**
     * As the tests compare: a color that is in the other picture, in the pixels around, is right.
     */
    private fun isDifferent(index: Int): Boolean =
        first[index] != second[index] &&
            (!isAround(first[index], second, index) || !isAround(second[index], first, index))

    private fun isAround(color: Int, pixels: IntArray, index: Int): Boolean {
        val column: Int = index % width
        val row: Int = index / width
        return Channels.all { shift ->
            var least = 255
            var most = 0
            for (y in max(0, row - 1)..min(height - 1, row + 1)) {
                for (x in max(0, column - 1)..min(width - 1, column + 1)) {
                    val value: Int = pixels[y * width + x] ushr shift and 0xFF
                    least = min(least, value)
                    most = max(most, value)
                }
            }
            (color ushr shift and 0xFF) in least - Tolerance..most + Tolerance
        }
    }

    private data class Area(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val pixels: Int,
    ) {
        val width: Int
            get() = right - left + 1

        val height: Int
            get() = bottom - top + 1

        operator fun contains(other: Area): Boolean =
            left <= other.left && top <= other.top && right >= other.right && bottom >= other.bottom

        operator fun plus(other: Area): Area =
            Area(
                left = min(left, other.left),
                top = min(top, other.top),
                right = max(right, other.right),
                bottom = max(bottom, other.bottom),
                pixels = pixels + other.pixels,
            )
    }

    private companion object {
        private val Channels: List<Int> = listOf(16, 8, 0)

        /** What a channel can differ, as in the tests: 0.03 of it. */
        private const val Tolerance: Int = 8

        private const val MaxCauses: Int = 3

        /** The pixels between two that are of the same difference. */
        private const val Together: Int = 4

        /** What a layer can be painted out of its box. */
        private const val Near: Int = 2

        /** What is seen around a layer, to find it if it is moved. */
        private const val Margin: Int = 4

        private const val MaxShift: Int = 6

        /** The part of the difference that can be left after moving a layer back. */
        private const val ErrorOfShift: Double = 0.35

        /** The distance to the color behind of a pixel that is of the layer. */
        private const val Ink: Int = 48

        private const val PartOfColor: Double = 0.5

        private const val MinOfColor: Int = 6

        private fun distance(one: Int, other: Int): Int = Channels.sumOf {
            abs((one ushr it and 0xFF) - (other ushr it and 0xFF))
        }

        private fun hex(color: Int): String = "#%06X".format(color and 0xFFFFFF)
    }
}
