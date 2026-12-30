package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.doubles.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test

/** The comparison of `penpotTest`, with the program that it runs in Node. */
internal class PenpotCompareTest {

    private val directory: File = createTempDirectory("penpot-compare").toFile()

    @AfterTest
    fun clean() {
        directory.deleteRecursively()
    }

    @Test
    fun `equal pictures are identical 1`() {
        compare("edge(20)", "edge(20)").shouldBe(Difference(0.0, isIdentical = true))
    }

    @Test
    fun `an edge a part of a pixel to a side is the same one 1`() {
        listOf(0.25, 0.5).forEach { compare("edge(20)", "edge(20 + $it)").part.shouldBe(0.0) }
        compare("edge(20.2)", "edge(20)").part.shouldBe(0.0)
    }

    @Test
    fun `a line that is only fainter is different 1`() {
        compare("line(0)", "line(128)").part.shouldBe(1.0 / Size)
    }

    @Test
    fun `an edge a whole pixel to a side is different 1`() {
        compare("edge(20)", "edge(21)").shouldBe(Difference(1.0 / Size, isIdentical = false))
    }

    @Test
    fun `a screen moved a pixel is different, across and down 1`() {
        compare("lines(0, 0)", "lines(1, 0)").part.shouldBeGreaterThan(0.1)
        compare("lines(0, 0)", "lines(0, 1)").part.shouldBeGreaterThan(0.1)
    }

    @Test
    fun `a border of one pixel drawn with two is different 1`() {
        compare("border(1)", "border(2)").part.shouldBeGreaterThan(0.05)
    }

    @Test
    fun `a color that nobody sees is the same, and another one is not 1`() {
        compare("plain(100)", "plain(104)").part.shouldBe(0.0)
        compare("plain(100)", "plain(120)").part.shouldBe(1.0)
    }

    @Test
    fun `what one picture has and the other one lacks is different 1`() {
        compare("plain(100)", "plain(100, $Size, ${Size / 2})").part.shouldBe(0.5)
    }

    private data class Difference(val part: Double, val isIdentical: Boolean)

    private fun compare(penpot: String, app: String): Difference {
        for (name in listOf("penpot-compare.mjs", "penpot-png.mjs")) {
            val code: ByteArray =
                checkNotNull(PenpotTestReport::class.java.getResource(name)).readBytes()
            directory.resolve(name).writeBytes(code)
        }
        val script: File = directory.resolve("test.mjs")
        script.writeText(Pictures + "\ncheck($penpot, $app)\n")
        val process: Process = ProcessBuilder("node", script.path).redirectErrorStream(true).start()
        val answer: String = process.inputStream.bufferedReader().readText().trim()
        check(process.waitFor(30, TimeUnit.SECONDS) && process.exitValue() == 0) { answer }
        val (part: String, isIdentical: String) = answer.split(" ")
        return Difference(part.toDouble(), isIdentical.toBoolean())
    }

    private companion object {

        const val Size: Int = 40

        /** Pictures in grays, which also go to PNG and back. */
        val Pictures: String =
            """
            import fs from 'node:fs'
            import { compare } from './penpot-compare.mjs'
            import { decode, encode } from './penpot-png.mjs'

            const paint = (color, width = $Size, height = $Size) => {
              const pixels = new Uint8Array(width * height * 4)
              for (let y = 0; y < height; y++) for (let x = 0; x < width; x++) {
                const value = Math.round(color(x, y))
                pixels.set([value, value, value, 255], (y * width + x) * 4)
              }
              return { width, height, pixels }
            }
            const plain = (gray, width, height) => paint(() => gray, width, height)
            /** Black up to `at`, whose part of a pixel blends, and white after it. */
            const edge = at => paint(x => 255 * Math.min(1, Math.max(0, x + 1 - at)))
            const lines = (right, down) => paint((x, y) => (x + right) % 4 === 0 || (y + down) % 4 === 0 ? 0 : 255)
            const line = gray => paint(x => x === 20 ? gray : 255)
            const border = width => paint((x, y) => Math.min(x, y, ${Size - 1} - x, ${Size - 1} - y) < width ? 0 : 255)
            const saved = picture => {
              fs.writeFileSync('picture.png', encode(picture))
              return decode('picture.png')
            }
            const check = (penpot, app) => {
              const { difference, isIdentical } = compare(saved(penpot), app)
              console.log(difference, isIdentical)
            }
            process.chdir(import.meta.dirname)
            """
                .trimIndent()
    }
}
