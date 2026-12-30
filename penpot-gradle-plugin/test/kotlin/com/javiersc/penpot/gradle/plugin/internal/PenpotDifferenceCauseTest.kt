package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.cli.CliPictureLayer
import java.awt.Color
import java.awt.Graphics2D
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals

class PenpotDifferenceCauseTest {

    private val total = CliPictureLayer("label", "text", 20.0, 10.0, 30.0, 12.0, text = "Total")
    private val card = CliPictureLayer("card", "frame", 5.0, 5.0, 90.0, 50.0, text = "")

    private fun picture(width: Int = 100, height: Int = 60, draw: Graphics2D.() -> Unit) =
        BufferedImage(width, height, BufferedImage.TYPE_INT_RGB).apply {
            createGraphics().apply {
                color = Color.WHITE
                fillRect(0, 0, width, height)
                color = Color.BLACK
                draw()
                dispose()
            }
        }

    private fun causes(penpot: BufferedImage, app: BufferedImage): List<String> =
        PenpotDifferenceCause(penpot, app, listOf(card, total)).sentences()

    /** Something that isn't equal to itself when it is moved. */
    private fun Graphics2D.letters(x: Int, y: Int) {
        fillRect(x, y, 3, 12)
        fillRect(x, y, 20, 3)
        fillRect(x + 24, y + 4, 4, 8)
    }

    @Test
    fun `equal pictures have no cause`() {
        assertEquals(emptyList(), causes(picture { letters(20, 10) }, picture { letters(20, 10) }))
    }

    @Test
    fun `a moved text`() {
        assertEquals(
            listOf("The text \"Total\" is 2 px to the right and 3 px higher"),
            causes(picture { letters(20, 10) }, picture { letters(22, 7) }),
        )
    }

    @Test
    fun `a text that is missing`() {
        assertEquals(
            listOf("The text \"Total\" isn't drawn in the app"),
            causes(picture { letters(20, 10) }, picture {}),
        )
    }

    @Test
    fun `a wider layer`() {
        assertEquals(
            listOf("The text \"Total\" is 4 px wider"),
            causes(picture { fillRect(20, 10, 24, 12) }, picture { fillRect(20, 10, 28, 12) }),
        )
    }

    @Test
    fun `another color`() {
        assertEquals(
            listOf("The text \"Total\" is #0000FF and not #FF0000"),
            causes(
                picture {
                    color = Color.RED
                    fillRect(20, 10, 30, 12)
                },
                picture {
                    color = Color.BLUE
                    fillRect(20, 10, 30, 12)
                },
            ),
        )
    }

    @Test
    fun `another size of the picture`() {
        assertEquals(
            listOf("The whole picture is 100 × 62 px and not 100 × 60"),
            causes(picture {}, picture(height = 62) {}),
        )
    }
}
