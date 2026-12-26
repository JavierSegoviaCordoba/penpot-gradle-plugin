package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

internal class PenpotDrawingGeneratorTest {

    private fun icon(name: String, vararg colors: String?): PenpotDrawing =
        PenpotDrawing(
            variants = listOf(mapOf("name" to name)),
            annotation = null,
            width = 24.0,
            height = 24.0,
            layers =
                colors.map { color ->
                    PenpotDrawnPath(
                        data = "M4 4H20",
                        isEvenOdd = false,
                        fill = PenpotPaint(color = color, gradient = null, opacity = 1.0),
                        stroke = null,
                    )
                },
            unsupported = emptyList(),
        )

    private fun generate(vararg icons: PenpotDrawing): PenpotGeneratedDrawings =
        PenpotDrawingGenerator(
                drawings =
                    PenpotDrawings(
                        icons = listOf(PenpotDrawnComponent("Icons / icon", icons.toList())),
                        images = emptyList(),
                    ),
                config = PenpotComponentsConfig(packageName = "sample", themeName = "Sample"),
            )
            .generate()

    @Test
    fun `an icon that can't be drawn is a box, so the screens that read it compile 1`() {
        val generated: PenpotGeneratedDrawings =
            generate(icon("home", null), icon("star", "#F4B942", "#3FB5EC"), icon("empty"))
        generated.violations
            .map { it.component }
            .shouldContainExactly(
                "Icons / icon (name=star)",
                "Icons / icon (name=empty)",
            )
        generated.icons.shouldContainExactly("icon.home", "icon.star", "icon.empty")
        with(generated.files.single().content) {
            shouldContain("    public val star: ImageVector by lazy {\n")
            shouldContain("addPathNodes(\"M1 1H23.0V23.0H1ZL23.0 23.0M23.0 1L1 23.0\")")
            shouldContain("addPathNodes(\"M4 4H20\")")
        }
        generate(icon("home", null)).violations.shouldBeEmpty()
    }

    /** A QR code of [size], with one color in its layers over the paper of its board. */
    private fun qrCode(size: String, ink: String = "color.ink"): PenpotDrawing {
        fun paint(token: String) =
            PenpotPaint(color = "#000000", gradient = null, opacity = 1.0, token = token)
        return PenpotDrawing(
            variants = listOf(mapOf("size" to size)),
            annotation = null,
            width = 24.0,
            height = 24.0,
            layers =
                listOf(
                    PenpotDrawnPath(
                        "M0 0H24V24H0Z",
                        false,
                        paint("color.paper"),
                        null,
                        isRoot = true,
                    ),
                    PenpotDrawnPath("M4 4H20", false, paint(ink), null),
                ),
            unsupported = emptyList(),
        )
    }

    private fun images(vararg drawings: PenpotDrawing): String =
        PenpotDrawingGenerator(
                drawings =
                    PenpotDrawings(
                        images = listOf(PenpotDrawnComponent("Images / qr code", drawings.toList()))
                    ),
                config = PenpotComponentsConfig(packageName = "sample", themeName = "Sample"),
            )
            .generate()
            .files
            .joinToString("\n") { it.content }

    @Test
    fun `the variants of a mask with the same colors are painted by the theme 1`() {
        val drawings: List<PenpotDrawing> = listOf(qrCode("small"), qrCode("large"))
        PenpotDrawnComponent("Images / qr code", drawings)
            .mask
            .shouldBe(PenpotMask("color.ink", background = "color.paper", border = null))
        images(*drawings.toTypedArray()).run {
            shouldContain("a mask that the theme paints in each component")
            shouldNotContain("M0 0H24V24H0Z")
        }
    }

    @Test
    fun `the variants of a drawing with other colors keep their own 1`() {
        val drawings: List<PenpotDrawing> = listOf(qrCode("small"), qrCode("large", "color.red"))
        PenpotDrawnComponent("Images / qr code", drawings).mask.shouldBe(null)
        images(*drawings.toTypedArray()).run {
            shouldNotContain("a mask that the theme paints")
            // The paper is drawn, as no component paints it
            shouldContain("M0 0H24V24H0Z")
        }
    }

    @Test
    fun `the names of the icons can start with a number and be in any language 1`() {
        val generated: PenpotGeneratedDrawings =
            generate(icon("24h", null), icon("botón de atrás", null), icon("дом", null))
        generated.icons.shouldContainExactly("icon._24h", "icon.botónDeAtrás", "icon.дом")
        generated.violations.shouldBeEmpty()
        generate(icon("→", null)).violations.single().message.shouldContain("no letters")
    }

    @Test
    fun `two icons with a name are one box 1`() {
        val generated: PenpotGeneratedDrawings =
            generate(icon("arrow left", null), icon("arrow-left", null), icon("home", null))
        generated.icons.shouldContainExactly("icon.arrowLeft", "icon.home")
        generated.violations.first().message.shouldContain("arrow")
    }

    @Test
    fun `the images are vector drawables of the resources of Compose 1`() {
        fun paint(color: String?, gradient: PenpotDrawnGradient? = null, opacity: Double = 1.0) =
            PenpotPaint(color = color, gradient = gradient, opacity = opacity)
        val sky =
            PenpotDrawnGradient(
                isRadial = false,
                startX = 0.0,
                startY = 0.0,
                endX = 0.0,
                endY = 40.0,
                radius = 0.0,
                stops =
                    listOf(
                        PenpotDrawnStop(0.0, "#a9dcd8", 1.0),
                        PenpotDrawnStop(1.0, "#ffffff", 0.5),
                    ),
            )
        val stroke = PenpotDrawnStroke(paint("#102030", opacity = 0.5), 2.0, "round", "round", null)
        val drawing =
            PenpotDrawing(
                variants = listOf(mapOf("place" to "big city", "ratio" to "2:1")),
                annotation = null,
                width = 80.0,
                height = 40.0,
                layers =
                    listOf(
                        PenpotDrawnPath("M0 0H80V40H0Z", false, paint(null, sky), null),
                        PenpotDrawnClip(
                            "M0 0H40V40H0Z",
                            listOf(PenpotDrawnPath("M4 4H20", true, null, stroke)),
                        ),
                    ),
                unsupported = emptyList(),
            )
        val generated: PenpotGeneratedDrawings =
            PenpotDrawingGenerator(
                    drawings =
                        PenpotDrawings(
                            images = listOf(PenpotDrawnComponent("Images / view", listOf(drawing)))
                        ),
                    config =
                        PenpotComponentsConfig(
                            packageName = "sample",
                            themeName = "Sample",
                            resources = PenpotResources("sample.resources", "Res"),
                        ),
                )
                .generate()
        generated.violations.shouldBeEmpty()
        generated.images.shouldContainExactly("image.view.bigCity.ratio2_1")
        with(generated.files.single().content) {
            shouldContain("import sample.resources.Res\n")
            shouldContain("import sample.resources.view_big_city_ratio2_1\n")
            shouldContain("painterResource(Res.drawable.view_big_city_ratio2_1)")
            shouldNotContain("ImageVector")
        }
        val file: PenpotGeneratedFile = generated.drawables.single()
        file.fileName.shouldBe("view_big_city_ratio2_1.xml")
        file.content.shouldBe(
            """
            |<!-- Generated by the Penpot Gradle plugin from the Penpot image `Images / view (place=big city, ratio=2:1)`. Do not edit it. -->
            |<vector xmlns:android="http://schemas.android.com/apk/res/android"
            |    xmlns:aapt="http://schemas.android.com/aapt"
            |    android:width="80dp"
            |    android:height="40dp"
            |    android:viewportWidth="80"
            |    android:viewportHeight="40">
            |    <path
            |        android:pathData="M0 0H80V40H0Z">
            |        <aapt:attr name="android:fillColor">
            |            <gradient android:type="linear" android:startX="0" android:startY="0" android:endX="0" android:endY="40">
            |                <item android:offset="0" android:color="#FFA9DCD8" />
            |                <item android:offset="0.125" android:color="#EFB4E0DD" />
            |                <item android:offset="0.25" android:color="#DFBFE5E2" />
            |                <item android:offset="0.375" android:color="#CFC9E9E7" />
            |                <item android:offset="0.5" android:color="#BFD4EEEC" />
            |                <item android:offset="0.625" android:color="#AFDFF2F0" />
            |                <item android:offset="0.75" android:color="#9FEAF6F5" />
            |                <item android:offset="0.875" android:color="#8FF4FBFA" />
            |                <item android:offset="1" android:color="#80FFFFFF" />
            |            </gradient>
            |        </aapt:attr>
            |    </path>
            |    <group>
            |        <clip-path android:pathData="M0 0H40V40H0Z" />
            |        <path
            |            android:pathData="M4 4H20"
            |            android:fillType="evenOdd"
            |            android:strokeColor="#FF102030"
            |            android:strokeAlpha="0.5"
            |            android:strokeWidth="2"
            |            android:strokeLineCap="round"
            |            android:strokeLineJoin="round" />
            |    </group>
            |</vector>
            |"""
                .trimMargin()
        )
    }
}
