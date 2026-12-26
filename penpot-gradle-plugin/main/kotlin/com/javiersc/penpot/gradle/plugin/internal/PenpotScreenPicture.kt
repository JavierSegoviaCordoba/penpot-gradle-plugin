package com.javiersc.penpot.gradle.plugin.internal

import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.math.abs

/** The picture of a screen that Penpot paints, made equal to what the app draws. */
internal object PenpotScreenPicture {

    /**
     * Cuts the [room] around the board of [drawn], gives it the [size] of the board in whole pixels
     * when it is a pixel away from it, puts it over the [background] and covers the system bars.
     *
     * Penpot gives a board that is 480.004 high, from the measure of a text, a picture of 481 rows,
     * and leaves transparent the corners that a dialog rounds, where its shadow is. The app draws
     * 480 rows and its background in the corners. A difference of more than a pixel in the size is
     * not mended: the comparison has to show it.
     */
    fun finish(
        drawn: BufferedImage,
        room: Int,
        size: Pair<Int, Int>?,
        background: Color?,
        top: Int,
        bottom: Int,
    ): BufferedImage {
        val painted: BufferedImage =
            drawn.getSubimage(room, room, drawn.width - 2 * room, drawn.height - 2 * room)
        val fits: Boolean =
            size != null &&
                abs(painted.width - size.first) <= 1 &&
                abs(painted.height - size.second) <= 1
        val width: Int = if (fits) size!!.first else painted.width
        val height: Int = if (fits) size!!.second else painted.height
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        if (background != null) {
            graphics.color = background
            graphics.fillRect(0, 0, width, height)
        }
        graphics.drawImage(painted, 0, 0, null)
        graphics.color = Color(PenpotScreenReferences.MaskColor)
        graphics.fillRect(0, 0, width, top)
        graphics.fillRect(0, height - bottom, width, bottom)
        graphics.dispose()
        return image
    }
}
