package com.javiersc.penpot.gradle.plugin.internal

import java.io.File
import java.nio.ByteBuffer

/** The height of the letters of a font over and under their baseline, for a size of 1. */
internal data class PenpotFontHeight(val ascent: Double, val descent: Double)

/**
 * What the line of a struck or an underlined text of a font depends on, for a size of 1: the
 * [thickness] that the font asks for, how far over the baseline it is struck out, and the height of
 * its [letters], the tallest of a capital and an `x`.
 */
internal data class PenpotFontLine(
    val thickness: Double,
    val strikeout: Double,
    val letters: Double,
)

/**
 * The fonts of the project, by the name of their family, which is the one that a typography token
 * has. Their heights say where the letters of a text rest: see [PenpotTextBaseline].
 */
internal class PenpotFonts(
    private val heights: Map<String, PenpotFontHeight> = emptyMap(),
    private val lines: Map<String, PenpotFontLine> = emptyMap(),
) {

    /** The height of the font [family], null if the project doesn't have it. */
    fun height(family: String): PenpotFontHeight? = heights[family.key()]

    /** What the lines over or under a text of [family] need, null if the project doesn't have it. */
    fun line(family: String): PenpotFontLine? = lines[family.key()]

    companion object {

        private const val TableRecords: Int = 12
        private const val TableRecord: Int = 16
        private const val NameRecords: Int = 6
        private const val NameRecord: Int = 12
        private const val Windows: Int = 3
        private const val Family: Int = 1
        /** The family of a font with more weights than the four of [Family], as `Medium`. */
        private const val WholeFamily: Int = 16

        /** The fonts of [files]; a family whose files have several heights isn't known. */
        fun of(files: Iterable<File>): PenpotFonts {
            val fonts: List<ByteArray> =
                files
                    .filter { it.isFile && it.extension.lowercase() in setOf("ttf", "otf") }
                    .map { it.readBytes() }
            return PenpotFonts(
                heights = fonts.mapNotNull(::read).byFamily(),
                lines =
                    fonts
                        .mapNotNull { font ->
                            val family: String = read(font)?.first ?: return@mapNotNull null
                            readLine(font)?.let { family to it }
                        }
                        .byFamily(),
            )
        }

        private fun <T> List<Pair<String, T>>.byFamily(): Map<String, T> =
            groupBy({ it.first.key() }, { it.second })
                .mapNotNull { (family, all) -> all.distinct().singleOrNull()?.let { family to it } }
                .toMap()

        private fun String.key(): String = trim().lowercase()

        /** Where the tables of [font] start, by their name. */
        private fun tables(font: ByteBuffer): Map<String, Int> =
            (0 until (font.getShort(4).toInt() and 0xFFFF)).associate { index ->
                val record: Int = TableRecords + index * TableRecord
                String(font.array(), record, 4, Charsets.ISO_8859_1) to font.getInt(record + 8)
            }

        /** What the lines of a font need, null if it can't be read or doesn't say it. */
        private fun readLine(bytes: ByteArray): PenpotFontLine? =
            runCatching {
                    val font: ByteBuffer = ByteBuffer.wrap(bytes)
                    fun short(at: Int): Int = font.getShort(at).toInt()
                    val tables: Map<String, Int> = tables(font)
                    val units: Double =
                        (short(tables.getValue("head") + 18) and 0xFFFF).toDouble()
                    val metrics: Int = tables.getValue("OS/2")
                    // The heights of the letters are there since its second version
                    if (short(metrics) < 2) return null
                    PenpotFontLine(
                        thickness = short(tables.getValue("post") + 10) / units,
                        strikeout = short(metrics + 28) / units,
                        letters = maxOf(short(metrics + 86), short(metrics + 88)) / units,
                    )
                }
                .getOrNull()

        /** The family and the height of a font, null if it can't be read or has a gap by line. */
        internal fun read(bytes: ByteArray): Pair<String, PenpotFontHeight>? =
            runCatching {
                    val font: ByteBuffer = ByteBuffer.wrap(bytes)
                    fun short(at: Int): Int = font.getShort(at).toInt()
                    fun unsigned(at: Int): Int = short(at) and 0xFFFF
                    val tables: Map<String, Int> = tables(font)
                    val units: Double = unsigned(tables.getValue("head") + 18).toDouble()
                    val lines: Int = tables.getValue("hhea")
                    if (short(lines + 8) != 0) return null
                    val names: Int = tables.getValue("name")
                    val texts: Int = names + unsigned(names + 4)
                    val families: Map<Int, String> =
                        (0 until unsigned(names + 2))
                            .map { names + NameRecords + it * NameRecord }
                            .filter { unsigned(it) == Windows }
                            .filter { unsigned(it + 6) in setOf(Family, WholeFamily) }
                            .associate { record ->
                                unsigned(record + 6) to
                                    String(
                                        bytes,
                                        texts + unsigned(record + 10),
                                        unsigned(record + 8),
                                        Charsets.UTF_16BE,
                                    )
                            }
                    val family: String = families[WholeFamily] ?: families.getValue(Family)
                    family to
                        PenpotFontHeight(
                            ascent = short(lines + 4) / units,
                            descent = -short(lines + 6) / units,
                        )
                }
                .getOrNull()
    }
}
