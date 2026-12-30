package com.javiersc.penpot.gradle.plugin.internal

import java.io.File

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

    /**
     * What the lines over or under a text of [family] need, null if the project doesn't have it.
     */
    fun line(family: String): PenpotFontLine? = lines[family.key()]

    companion object {

        /** The fonts of [files]; a family whose files have several heights isn't known. */
        fun of(files: Iterable<File>): PenpotFonts {
            val fonts: List<PenpotFontFile.Read> =
                readings(files).values.filterIsInstance<PenpotFontFile.Read>()
            return PenpotFonts(
                heights = heights(fonts).mapNotNullValues { it.singleOrNull() },
                lines =
                    fonts
                        .mapNotNull { font -> font.line?.let { font.family to it } }
                        .byFamily()
                        .mapNotNullValues { it.singleOrNull() },
            )
        }

        /** Why some of the [files] don't say where their letters rest, each one with its name. */
        fun problems(files: Iterable<File>): List<String> {
            val readings: Map<File, PenpotFontFile> = readings(files)
            val ofFiles: List<String> = readings.mapNotNull { (file, font) ->
                when (font) {
                    is PenpotFontFile.Unreadable -> "`${file.name}` can't be read: ${font.why}"
                    is PenpotFontFile.Read ->
                        "`${file.name}` has a gap between its lines, which isn't supported"
                            .takeIf { font.height == null }
                }
            }
            val ofFamilies: List<String> =
                heights(readings.values.filterIsInstance<PenpotFontFile.Read>())
                    .filterValues { it.size > 1 }
                    .map { (family, _) ->
                        "the files of the family `$family` have letters of several heights"
                    }
            return ofFiles + ofFamilies
        }

        private fun readings(files: Iterable<File>): Map<File, PenpotFontFile> =
            files
                .filter { it.isFile && it.extension.lowercase() in setOf("ttf", "otf") }
                .associateWith { PenpotFontFile.read(it.readBytes()) }

        private fun heights(fonts: List<PenpotFontFile.Read>): Map<String, List<PenpotFontHeight>> =
            fonts.mapNotNull { font -> font.height?.let { font.family to it } }.byFamily()

        /** The different values of each family. */
        private fun <T> List<Pair<String, T>>.byFamily(): Map<String, List<T>> =
            groupBy({ it.first.key() }, { it.second }).mapValues { (_, all) -> all.distinct() }

        private fun <T, R : Any> Map<String, T>.mapNotNullValues(of: (T) -> R?): Map<String, R> =
            mapNotNull { (key, value) ->
                of(value)?.let { key to it }
            }
            .toMap()

        private fun String.key(): String = trim().lowercase()
    }
}
