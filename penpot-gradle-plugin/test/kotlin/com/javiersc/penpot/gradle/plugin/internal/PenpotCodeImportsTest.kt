package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.ScreensLayoutFixture.layoutTokens
import com.javiersc.penpot.gradle.plugin.internal.ScreensLayoutFixture.text
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** Each piece of code says what it imports, and which shared files it uses. */
internal class PenpotCodeImportsTest {

    private val label: PenpotComponentParameter =
        ScreenFixture.parameter("label", "String", PenpotParameterContent.Text("label"))

    private fun shape(default: String, shared: PenpotCode?): PenpotComponentParameter =
        ScreenFixture.parameter(
                name = "shape",
                type = "Shape",
                content = PenpotParameterContent.Other,
                hasDefault = true,
                kind = PenpotComponentParameter.Kind.Style,
            )
            .copy(default = default, sharedDefault = shared)

    /** A screen with a link in a copy of a component with [shape], which isn't clicked itself. */
    private fun home(shape: PenpotComponentParameter): String {
        val look = PenpotClickEffects.Look(PenpotClickEffects.Kind.Layer)
        val (name: String, api: PenpotComponentApi) =
            ScreenFixture.api("Inputs / tag", label, shape)
        val copy: String =
            ScreenFixture.copy(
                "total",
                "Inputs / tag",
                ScreenFixture.text("label", "Total"),
                more = ScreenFixture.link("Home"),
            )
        return ScreenFixture.generate(
                ScreenFixture.screens("Home", copy),
                name to api.copy(clickLooks = mapOf(emptyMap<String, String>() to look)),
            )
            .files
            .getValue("HomeScreen.kt")
    }

    private fun generator(
        layer: String,
        componentFiles: Set<PenpotSharedFile> = emptySet(),
    ): PenpotScreensGenerator =
        PenpotScreensGenerator(
            screens =
                parsed(
                    """{ "screens": [${ScreenFixture.screens("Home", layer)}], "components": {}, "images": {} }"""
                ),
            tokensJson = layoutTokens,
            apis = emptyMap(),
            packageName = "com.example.design",
            themeName = "Sample",
            componentFiles = componentFiles,
        )

    @Test
    fun `the click of a copy has the shape of its component with all its imports 1`() {
        val code = "RoundedCornerShape(topStart = SampleTheme.radius.md, topEnd = 0.dp)"
        val imports: Set<String> =
            setOf(PenpotComponentImports.RoundedCornerShape, PenpotComponentImports.Dp)
        home(shape(code, PenpotCode(code, imports))).run {
            shouldContain("shape = $code")
            imports.forEach { shouldContain("import $it\n") }
        }
    }

    @Test
    fun `a shape that changes with the variant isn't the one of the click 1`() {
        home(shape("when (state) { State.On -> CircleShape }", shared = null)).run {
            shouldNotContain("shape = ")
            shouldNotContain("import ${PenpotComponentImports.CircleShape}")
        }
    }

    @Test
    fun `layers at the end of a row with a gap import the alignment of their arrangement 1`() {
        val row: String =
            ScreenFixture.row(
                "actions",
                text("title"),
                more =
                    """, "layoutJustifyContent": "end", "layoutGap": { "columnGap": 12 }, "appliedTokens": { "columnGap": "space.sm" }""",
            )
        generator(row).generate().files.getValue("HomeScreen.kt").run {
            shouldContain("Arrangement.spacedBy(SampleTheme.space.sm, Alignment.End)")
            shouldContain("import ${PenpotComponentImports.Alignment}\n")
        }
    }

    @Test
    fun `the screens don't write again the shared files of the components 1`() {
        fun files(componentFiles: Set<PenpotSharedFile>): Set<String> =
            generator(text("title"), componentFiles).generate().files.keys
        files(emptySet()).run {
            shouldContain("SampleBaseText.kt")
            shouldContain(PenpotTextBaseline.ScreensFile)
            shouldContain(PenpotTextWidth.ScreensFile)
            shouldNotContain(PenpotPictureGlow.ScreensFile)
        }
        files(setOf(PenpotSharedFile.BaseText)).shouldNotContain("SampleBaseText.kt")
    }
}
