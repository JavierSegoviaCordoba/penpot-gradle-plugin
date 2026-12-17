package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sqrt

internal data class PenpotPoint(val x: Double, val y: Double) {

    /** The point at the fraction [t] of the line to [other]. */
    fun towards(other: PenpotPoint, t: Double): PenpotPoint =
        PenpotPoint(x + (other.x - x) * t, y + (other.y - y) * t)

    fun distanceTo(other: PenpotPoint): Double = hypot(other.x - x, other.y - y)
}

/** The bounds of a path, without its stroke. */
internal data class PenpotBounds(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
) {
    val width: Double = right - left
    val height: Double = bottom - top
}

/** A matrix in the order of SVG: `x' = a·x + c·y + e` and `y' = b·x + d·y + f`. */
internal data class PenpotMatrix(
    val a: Double,
    val b: Double,
    val c: Double,
    val d: Double,
    val e: Double,
    val f: Double,
) {
    fun map(point: PenpotPoint): PenpotPoint =
        PenpotPoint(a * point.x + c * point.y + e, b * point.x + d * point.y + f)

    companion object {
        fun translation(x: Double, y: Double): PenpotMatrix =
            PenpotMatrix(a = 1.0, b = 0.0, c = 0.0, d = 1.0, e = x, f = y)
    }
}

/** A path with the absolute commands that Penpot keeps: move, line, cubic curve and close. */
internal class PenpotPath(private val segments: List<Segment>) {

    internal data class Segment(val command: Char, val points: List<PenpotPoint>)

    val isEmpty: Boolean = segments.none { it.command == 'L' || it.command == 'C' }

    fun map(matrix: PenpotMatrix): PenpotPath =
        PenpotPath(segments.map { it.copy(points = it.points.map(matrix::map)) })

    /** If it is the [other] path, with every point at less than [tolerance]. */
    fun isSame(other: PenpotPath, tolerance: Double): Boolean =
        segments.size == other.segments.size &&
            segments.zip(other.segments).all { (first, second) ->
                first.command == second.command &&
                    first.points.zip(second.points).all { (a, b) ->
                        abs(a.x - b.x) <= tolerance && abs(a.y - b.y) <= tolerance
                    }
            }

    /**
     * A part of it, from a move, draws something whose points are all at less than [tolerance] from
     * where it starts: a dot, which only round caps make visible.
     */
    fun hasDot(tolerance: Double): Boolean {
        var start: PenpotPoint? = null
        var draws = false
        var isNear = true
        fun isDot(): Boolean = start != null && draws && isNear
        segments.forEach { segment ->
            if (segment.command == 'M') {
                if (isDot()) return true
                start = segment.points.last()
                draws = false
                isNear = true
            } else {
                draws = true
                val from: PenpotPoint = start ?: PenpotPoint(0.0, 0.0)
                isNear = isNear && segment.points.all { it.distanceTo(from) < tolerance }
            }
        }
        return isDot()
    }

    /** The box of its points and of the extremes of its curves, or null without points. */
    fun bounds(): PenpotBounds? {
        val points: MutableList<PenpotPoint> = mutableListOf()
        forEachDrawn { start, segment ->
            points += start
            points += segment.points.last()
            if (segment.command == 'C') {
                val curve: List<PenpotPoint> = listOf(start) + segment.points
                val extremes: List<Double> =
                    extremes(curve.map { it.x }) + extremes(curve.map { it.y })
                points += extremes.map { t -> split(curve, t).first.last() }
            }
        }
        if (points.isEmpty()) return null
        return PenpotBounds(
            left = points.minOf { it.x },
            top = points.minOf { it.y },
            right = points.maxOf { it.x },
            bottom = points.maxOf { it.y },
        )
    }

    /** Where the derivative of a cubic curve is zero, for one axis. */
    private fun extremes(values: List<Double>): List<Double> {
        val (p0: Double, p1: Double, p2: Double, p3: Double) = values
        val a: Double = -p0 + 3 * p1 - 3 * p2 + p3
        val b: Double = 2 * (p0 - 2 * p1 + p2)
        val c: Double = p1 - p0
        val roots: List<Double> =
            if (abs(a) < Epsilon) {
                if (abs(b) < Epsilon) emptyList() else listOf(-c / b)
            } else {
                val discriminant: Double = b * b - 4 * a * c
                if (discriminant < 0) emptyList()
                else {
                    val root: Double = sqrt(discriminant)
                    listOf((-b + root) / (2 * a), (-b - root) / (2 * a))
                }
            }
        return roots.filter { it > 0.0 && it < 1.0 }
    }

    /**
     * The path cut in dashes, as an SVG `stroke-dasharray` draws it, as an `ImageVector` has no
     * dashes: each part of the path starts with the first of the [intervals], a dash, followed by a
     * gap.
     */
    fun dashed(intervals: List<Double>): PenpotPath {
        val total: Double = intervals.sum()
        if (intervals.isEmpty() || total <= 0.0) return this
        val all: List<Double> = if (intervals.size % 2 == 0) intervals else intervals + intervals
        val out: MutableList<Segment> = mutableListOf()
        var index = 0
        var left: Double = all[0]
        var isDrawing = false
        fun restart() {
            index = 0
            left = all[0]
            isDrawing = false
        }
        forEachDrawn(onMove = ::restart) { start, segment ->
            var rest: List<PenpotPoint> = listOf(start) + segment.points
            while (true) {
                val length: Double = length(rest)
                val isDash: Boolean = index % 2 == 0
                val part: List<PenpotPoint> =
                    if (length <= left) rest
                    else {
                        val (first: List<PenpotPoint>, second: List<PenpotPoint>) =
                            split(rest, timeAt(rest, left))
                        rest = second
                        first
                    }
                if (isDash) {
                    if (!isDrawing) out += Segment('M', listOf(part.first()))
                    out += Segment(if (part.size == 2) 'L' else 'C', part.drop(1))
                    isDrawing = true
                }
                if (length <= left) {
                    left -= length
                    break
                }
                index = (index + 1) % all.size
                left = all[index]
                isDrawing = false
            }
        }
        return PenpotPath(out)
    }

    /** Each line and curve with the point where it starts; a close is the line that it draws. */
    private fun forEachDrawn(onMove: () -> Unit = {}, action: (PenpotPoint, Segment) -> Unit) {
        var start = PenpotPoint(0.0, 0.0)
        var current: PenpotPoint = start
        segments.forEach { segment ->
            when (segment.command) {
                'M' -> {
                    onMove()
                    start = segment.points.last()
                    current = start
                }
                'Z' -> {
                    if (current != start) action(current, Segment('L', listOf(start)))
                    current = start
                }
                else -> {
                    action(current, segment)
                    current = segment.points.last()
                }
            }
        }
    }

    /**
     * The path as SVG data, relative and with two decimals, the shortest one: `m3 4h2.5v-1z`. The
     * positions are rounded, not the distances, so the errors don't add up.
     */
    fun toData(): String = buildString {
        var currentX = 0L
        var currentY = 0L
        var startX = 0L
        var startY = 0L
        var previous: Char? = null
        fun append(command: Char, values: List<Long>) {
            if (command != previous || command == 'm') append(command)
            values.forEachIndexed { index, value ->
                val text: String = value.hundredths()
                val isFirst: Boolean = index == 0 && (command != previous || command == 'm')
                if (!isFirst && !text.startsWith("-")) append(' ')
                append(text)
            }
            previous = command
        }
        segments.forEach { segment ->
            if (segment.command == 'Z') {
                append('z')
                previous = 'z'
                currentX = startX
                currentY = startY
                return@forEach
            }
            val points: List<Pair<Long, Long>> =
                segment.points.map { (x, y) -> round(x * 100).toLong() to round(y * 100).toLong() }
            val values: List<Long> = points.flatMap { (x, y) -> listOf(x - currentX, y - currentY) }
            when {
                segment.command == 'M' -> append('m', values)
                segment.command == 'C' -> append('c', values)
                values[1] == 0L && values[0] != 0L -> append('h', values.take(1))
                values[0] == 0L && values[1] != 0L -> append('v', values.drop(1))
                else -> append('l', values)
            }
            currentX = points.last().first
            currentY = points.last().second
            if (segment.command == 'M') {
                startX = currentX
                startY = currentY
            }
        }
    }

    /** 150 is `1.5`, and -50 is `-.5`. */
    private fun Long.hundredths(): String {
        val sign: String = if (this < 0) "-" else ""
        val whole: Long = abs(this) / 100
        val decimals: String = (abs(this) % 100).toString().padStart(2, '0').trimEnd('0')
        return when {
            decimals.isEmpty() -> "$sign$whole"
            whole == 0L -> "$sign.$decimals"
            else -> "$sign$whole.$decimals"
        }
    }

    companion object {

        private const val Epsilon: Double = 1e-9

        /** How many lines measure a curve. */
        private const val CurveLines: Int = 64

        /** How far the control points of a quarter of a circle are. */
        private const val Circle: Double = 0.5522847498

        private val Command: Regex = Regex("([A-Za-z])([^A-DF-Za-df-z]*)")

        private val Number: Regex = Regex("""[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?""")

        /** Penpot's path data, or null if it has other commands. */
        fun parseOrNull(data: String): PenpotPath? {
            val segments: MutableList<Segment> = mutableListOf()
            Command.findAll(data).forEach { match ->
                val command: Char = match.groupValues[1].single()
                val values: List<Double> =
                    Number.findAll(match.groupValues[2]).map { it.value.toDouble() }.toList()
                val size: Int =
                    when (command) {
                        'M',
                        'L' -> 2
                        'C' -> 6
                        'Z',
                        'z' -> 0
                        else -> return null
                    }
                if (size == 0) {
                    segments += Segment('Z', emptyList())
                } else {
                    if (values.isEmpty() || values.size % size != 0) return null
                    values.chunked(size).forEachIndexed { index, chunk ->
                        // The points after the first one of a move are lines
                        segments +=
                            Segment(
                                if (command == 'M' && index > 0) 'L' else command,
                                chunk.chunked(2).map { (x, y) -> PenpotPoint(x, y) },
                            )
                    }
                }
            }
            return PenpotPath(segments)
        }

        /** A rectangle, with the [radii] of its corners clockwise from the top left one. */
        fun rectangle(bounds: PenpotBounds, radii: List<Double> = List(4) { 0.0 }): PenpotPath {
            // As in CSS, the radii that don't fit in a side are all reduced
            val sides: List<Pair<Double, Double>> =
                listOf(
                    bounds.width to radii[0] + radii[1],
                    bounds.height to radii[1] + radii[2],
                    bounds.width to radii[2] + radii[3],
                    bounds.height to radii[3] + radii[0],
                )
            val scale: Double =
                sides.filter { it.second > 0.0 }.minOfOrNull { it.first / it.second } ?: 1.0
            val (r1: Double, r2: Double, r3: Double, r4: Double) =
                radii.map { max(0.0, it) * min(1.0, scale) }
            val (left: Double, top: Double, right: Double, bottom: Double) = bounds
            fun line(x: Double, y: Double) = Segment('L', listOf(PenpotPoint(x, y)))
            fun corner(from: PenpotPoint, corner: PenpotPoint, to: PenpotPoint): Segment =
                Segment(
                    'C',
                    listOf(from.towards(corner, Circle), to.towards(corner, Circle), to),
                )
            return PenpotPath(
                buildList {
                    add(Segment('M', listOf(PenpotPoint(left + r1, top))))
                    add(line(right - r2, top))
                    if (r2 > 0.0)
                        add(
                            corner(
                                PenpotPoint(right - r2, top),
                                PenpotPoint(right, top),
                                PenpotPoint(right, top + r2),
                            )
                        )
                    add(line(right, bottom - r3))
                    if (r3 > 0.0)
                        add(
                            corner(
                                PenpotPoint(right, bottom - r3),
                                PenpotPoint(right, bottom),
                                PenpotPoint(right - r3, bottom),
                            )
                        )
                    add(line(left + r4, bottom))
                    if (r4 > 0.0)
                        add(
                            corner(
                                PenpotPoint(left + r4, bottom),
                                PenpotPoint(left, bottom),
                                PenpotPoint(left, bottom - r4),
                            )
                        )
                    if (r1 > 0.0) {
                        add(line(left, top + r1))
                        add(
                            corner(
                                PenpotPoint(left, top + r1),
                                PenpotPoint(left, top),
                                PenpotPoint(left + r1, top),
                            )
                        )
                    }
                    add(Segment('Z', emptyList()))
                }
            )
        }

        fun ellipse(bounds: PenpotBounds): PenpotPath {
            val (left: Double, top: Double, right: Double, bottom: Double) = bounds
            val x: Double = (left + right) / 2
            val y: Double = (top + bottom) / 2
            fun quarter(from: PenpotPoint, corner: PenpotPoint, to: PenpotPoint): Segment =
                Segment(
                    'C',
                    listOf(from.towards(corner, Circle), to.towards(corner, Circle), to),
                )
            val north = PenpotPoint(x, top)
            val east = PenpotPoint(right, y)
            val south = PenpotPoint(x, bottom)
            val west = PenpotPoint(left, y)
            return PenpotPath(
                listOf(
                    Segment('M', listOf(north)),
                    quarter(north, PenpotPoint(right, top), east),
                    quarter(east, PenpotPoint(right, bottom), south),
                    quarter(south, PenpotPoint(left, bottom), west),
                    quarter(west, PenpotPoint(left, top), north),
                    Segment('Z', emptyList()),
                )
            )
        }

        /** The two parts of a line or a curve, cut at [t]. */
        private fun split(
            points: List<PenpotPoint>,
            t: Double,
        ): Pair<List<PenpotPoint>, List<PenpotPoint>> {
            val first: MutableList<PenpotPoint> = mutableListOf(points.first())
            val second: MutableList<PenpotPoint> = mutableListOf(points.last())
            var level: List<PenpotPoint> = points
            while (level.size > 1) {
                level = level.zipWithNext { a, b -> a.towards(b, t) }
                first += level.first()
                second += level.last()
            }
            return first to second.reversed()
        }

        private fun lines(points: List<PenpotPoint>): List<PenpotPoint> =
            if (points.size == 2) points
            else (0..CurveLines).map { split(points, it.toDouble() / CurveLines).first.last() }

        private fun length(points: List<PenpotPoint>): Double =
            lines(points).zipWithNext { a, b -> a.distanceTo(b) }.sum()

        /** Where a line or a curve has the length [distance] from its start, from 0 to 1. */
        private fun timeAt(points: List<PenpotPoint>, distance: Double): Double {
            val lines: List<PenpotPoint> = lines(points)
            var left: Double = distance
            lines.zipWithNext().forEachIndexed { index, (a, b) ->
                val length: Double = a.distanceTo(b)
                if (length >= left && length > 0.0) {
                    return (index + left / length) / (lines.size - 1)
                }
                left -= length
            }
            return 1.0
        }
    }
}
