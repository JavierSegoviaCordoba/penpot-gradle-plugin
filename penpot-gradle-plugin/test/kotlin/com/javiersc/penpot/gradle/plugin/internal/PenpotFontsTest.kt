package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test

class PenpotFontsTest {

    private val directory: File = createTempDirectory("fonts").toFile()

    @AfterTest
    fun delete() {
        directory.deleteRecursively()
    }

    @Test
    fun `a font has its height by its family 1`() {
        file("sample_bold.ttf", font("Sample", ascent = 984, descent = -292))
        file("sample_medium.ttf", font("Sample Medium", "Sample", ascent = 984, descent = -292))
        file("notes.txt", byteArrayOf(1))
        file("broken.ttf", byteArrayOf(1, 2, 3))
        val fonts: PenpotFonts = PenpotFonts.of(directory.listFiles().orEmpty().toList())
        fonts.height("sample").shouldBe(PenpotFontHeight(ascent = 0.984, descent = 0.292))
        fonts.height("Sample Medium").shouldBeNull()
        fonts.height("Other").shouldBeNull()
    }

    @Test
    fun `a family with several heights or with a gap by line is not known 1`() {
        file("a.ttf", font("Sample", ascent = 984, descent = -292))
        file("b.ttf", font("Sample", ascent = 900, descent = -292))
        file("c.ttf", font("Gap", ascent = 900, descent = -200, gap = 50))
        val fonts: PenpotFonts = PenpotFonts.of(directory.listFiles().orEmpty().toList())
        fonts.height("Sample").shouldBeNull()
        fonts.height("Gap").shouldBeNull()
    }

    @Test
    fun `each font whose height isn't known says why 1`() {
        file("a.ttf", font("Sample", ascent = 984, descent = -292))
        file("b.ttf", font("Sample", ascent = 900, descent = -292))
        file("gap.ttf", font("Gap", ascent = 900, descent = -200, gap = 50))
        file("cut.ttf", font("Cut", ascent = 900, descent = -200).copyOf(20))
        file("empty.ttf", ByteArray(12))
        PenpotFonts.problems(directory.listFiles().orEmpty().sorted())
            .shouldContainExactly(
                "`cut.ttf` can't be read: the file is cut",
                "`empty.ttf` can't be read: it has no `head` table",
                "`gap.ttf` has a gap between its lines, which isn't supported",
                "the files of the family `sample` have letters of several heights",
            )
    }

    @Test
    fun `a text rests by the height of its font, or by its line without it 1`() {
        val themes = PenpotThemes(PenpotTokens.parse(Tokens))
        val fonts = PenpotFonts(mapOf("sample" to PenpotFontHeight(0.984, 0.292)))
        PenpotTextBaseline.arguments(themes, fonts, "type.title")
            .map { (name, value) -> name to value.code }
            .shouldContainExactly(
                "size" to "28.sp",
                "line" to "33.6.sp",
                "ascent" to "0.984f",
                "descent" to "0.292f",
            )
        PenpotTextBaseline.arguments(themes, PenpotFonts(), "type.title")
            .shouldContainExactly("rounding" to PenpotCode("0.4f"))
    }

    private fun file(name: String, bytes: ByteArray) {
        directory.resolve(name).writeBytes(bytes)
    }

    /** The tables of a font that say its family and its height, in units of a thousandth. */
    private fun font(
        family: String,
        wholeFamily: String? = null,
        ascent: Int,
        descent: Int,
        gap: Int = 0,
    ): ByteArray {
        val head: ByteArray = bytes {
            write(ByteArray(18))
            writeShort(1000)
        }
        val lines: ByteArray = bytes {
            writeInt(0x10000)
            writeShort(ascent)
            writeShort(descent)
            writeShort(gap)
        }
        val families: List<Pair<Int, ByteArray>> =
            listOfNotNull(1 to family, wholeFamily?.let { 16 to it }).map { (id, name) ->
                id to name.toByteArray(Charsets.UTF_16BE)
            }
        val names: ByteArray = bytes {
            writeShort(0)
            writeShort(families.size)
            writeShort(6 + families.size * 12)
            var offset = 0
            families.forEach { (id, name) ->
                listOf(3, 1, 0x409, id, name.size, offset).forEach(::writeShort)
                offset += name.size
            }
            families.forEach { (_, name) -> write(name) }
        }
        val tables: List<Pair<String, ByteArray>> =
            listOf("head" to head, "hhea" to lines, "name" to names)
        return bytes {
            writeInt(0x10000)
            writeShort(tables.size)
            write(ByteArray(6))
            var offset: Int = 12 + tables.size * 16
            tables.forEach { (name, table) ->
                writeBytes(name)
                writeInt(0)
                writeInt(offset)
                writeInt(table.size)
                offset += table.size
            }
            tables.forEach { (_, table) -> write(table) }
        }
    }

    private fun bytes(write: DataOutputStream.() -> Unit): ByteArray =
        ByteArrayOutputStream().also { DataOutputStream(it).write() }.toByteArray()

    private companion object {
        const val Tokens: String =
            """
            {
              "base": { "type": { "title": { "${'$'}type": "typography", "${'$'}value": {
                "fontFamilies": ["Sample"], "fontSizes": "28", "fontWeights": "700", "lineHeights": "1.2"
              } } } },
              "${'$'}themes": [],
              "${'$'}metadata": { "tokenSetOrder": ["base"] }
            }
            """
    }
}
