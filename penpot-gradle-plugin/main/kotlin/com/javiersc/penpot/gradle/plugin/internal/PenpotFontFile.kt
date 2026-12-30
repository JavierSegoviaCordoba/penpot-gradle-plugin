package com.javiersc.penpot.gradle.plugin.internal

import java.nio.ByteBuffer

/** What the file of a font says. */
internal sealed interface PenpotFontFile {

    /**
     * The [height] is null if the font has a gap between its lines, and the [line] if it is too old
     * to say it.
     */
    data class Read(
        val family: String,
        val height: PenpotFontHeight?,
        val line: PenpotFontLine?,
    ) : PenpotFontFile

    data class Unreadable(val why: String) : PenpotFontFile

    companion object {

        fun read(bytes: ByteArray): PenpotFontFile =
            try {
                val tables = PenpotFontTables(bytes)
                Read(family = tables.family(), height = tables.height(), line = tables.line())
            } catch (exception: PenpotFontException) {
                Unreadable(exception.message.orEmpty())
            } catch (_: IndexOutOfBoundsException) {
                Unreadable("the file is cut")
            }
    }
}

private class PenpotFontException(message: String) : RuntimeException(message)

/** The tables of a font, in the places that OpenType gives to each value. */
private class PenpotFontTables(private val bytes: ByteArray) {

    private val font: ByteBuffer = ByteBuffer.wrap(bytes)

    /** Where the tables start, by their name. */
    private val starts: Map<String, Int> =
        (0 until unsigned(4)).associate { index ->
            val record: Int = TableRecords + index * TableRecord
            String(bytes, record, 4, Charsets.ISO_8859_1) to font.getInt(record + 8)
        }

    private val units: Double = unsigned(start("head") + 18).toDouble()

    fun family(): String {
        val names: Int = start("name")
        val texts: Int = names + unsigned(names + 4)
        val families: Map<Int, String> =
            (0 until unsigned(names + 2))
                .map { names + NameRecords + it * NameRecord }
                .filter { unsigned(it) == Windows }
                .filter { unsigned(it + 6) in setOf(Family, WholeFamily) }
                .associate { record ->
                    val start: Int = texts + unsigned(record + 10)
                    unsigned(record + 6) to
                        String(bytes, start, unsigned(record + 8), Charsets.UTF_16BE)
                }
        return families[WholeFamily]
            ?: families[Family]
            ?: throw PenpotFontException("it doesn't say its family")
    }

    fun height(): PenpotFontHeight? {
        val lines: Int = start("hhea")
        if (short(lines + 8) != 0) return null
        return PenpotFontHeight(
            ascent = short(lines + 4) / units,
            descent = -short(lines + 6) / units,
        )
    }

    fun line(): PenpotFontLine? {
        val metrics: Int = starts["OS/2"] ?: return null
        val post: Int = starts["post"] ?: return null
        // The heights of the letters are there since its second version
        if (short(metrics) < 2) return null
        return PenpotFontLine(
            thickness = short(post + 10) / units,
            strikeout = short(metrics + 28) / units,
            letters = maxOf(short(metrics + 86), short(metrics + 88)) / units,
        )
    }

    private fun start(table: String): Int =
        starts[table] ?: throw PenpotFontException("it has no `$table` table")

    private fun short(at: Int): Int = font.getShort(at).toInt()

    private fun unsigned(at: Int): Int = short(at) and 0xFFFF

    private companion object {
        const val TableRecords: Int = 12
        const val TableRecord: Int = 16
        const val NameRecords: Int = 6
        const val NameRecord: Int = 12
        const val Windows: Int = 3
        const val Family: Int = 1
        /** The family of a font with more weights than the four of [Family], as `Medium`. */
        const val WholeFamily: Int = 16
    }
}
