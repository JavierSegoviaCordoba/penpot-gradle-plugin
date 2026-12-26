package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.shouldBe
import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.test.Test

/** The picture that Penpot paints of a screen, made equal to the one of the app. */
internal class PenpotScreenPictureTest {

    private val white: Int = Color.WHITE.rgb
    private val background: Color = Color(0xF2F6F8)

    /**
     * A picture of a board, with `room` of transparent pixels around it and a transparent corner.
     */
    private fun board(width: Int, height: Int, room: Int = 0): BufferedImage {
        val image = BufferedImage(width + 2 * room, height + 2 * room, BufferedImage.TYPE_INT_ARGB)
        for (y in room until room + height) for (x in room until room + width) {
            image.setRGB(x, y, white)
        }
        image.setRGB(room, room, 0)
        return image
    }

    @Test
    fun `a row of a board that is a measure of a text too high is cut`() {
        val drawn: BufferedImage = board(width = 12, height = 11)
        val image = PenpotScreenPicture.finish(drawn, 0, 12 to 10, background, 0, 0)
        (image.width to image.height).shouldBe(12 to 10)
    }

    @Test
    fun `the corners that are transparent take the background of the test`() {
        val image = PenpotScreenPicture.finish(board(12, 10), 0, 12 to 10, background, 0, 0)
        (image.getRGB(0, 0) and 0xFFFFFF).shouldBe(0xF2F6F8)
        image.getRGB(0, 0).ushr(24).shouldBe(0xFF)
        image.getRGB(5, 5).shouldBe(white)
    }

    @Test
    fun `the room around the board is cut, with its shadow in the corners kept`() {
        val drawn: BufferedImage = board(12, 10, room = 2)
        drawn.setRGB(2, 2, Color.GRAY.rgb)
        val image = PenpotScreenPicture.finish(drawn, 2, 12 to 10, background, 0, 0)
        (image.width to image.height).shouldBe(12 to 10)
        image.getRGB(0, 0).shouldBe(Color.GRAY.rgb)
    }

    @Test
    fun `a size that is more than a pixel away is left as it is for the comparison to say it`() {
        val image = PenpotScreenPicture.finish(board(12, 14), 0, 12 to 10, background, 0, 0)
        (image.width to image.height).shouldBe(12 to 14)
    }

    @Test
    fun `the system bars are covered`() {
        val image = PenpotScreenPicture.finish(board(12, 10), 0, 12 to 10, background, 2, 1)
        image.getRGB(6, 1).shouldBe(PenpotScreenReferences.MaskColor)
        image.getRGB(6, 9).shouldBe(PenpotScreenReferences.MaskColor)
        image.getRGB(6, 5).shouldBe(white)
    }
}
