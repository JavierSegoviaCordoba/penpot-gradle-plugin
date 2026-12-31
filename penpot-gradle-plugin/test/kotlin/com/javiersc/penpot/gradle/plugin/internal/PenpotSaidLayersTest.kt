package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** An optional board that only has one thing to say isn't drawn when there is nothing to say. */
class PenpotSaidLayersTest {

    @Test
    fun `a badge with an empty count isn't drawn 1`() {
        val file: String = generated(listOf("count"), hides = "badge")
        file.shouldContain("    count: String,\n")
        file.shouldContain("    showBadge: Boolean = count.isNotEmpty(),\n")
        file.shouldContain(
            "@param showBadge if `badge` is drawn, by default if `count` isn't empty."
        )
        file.shouldContain("if (showBadge) {")
    }

    @Test
    fun `a board with several texts is drawn by default 1`() {
        generated(listOf("count", "unit"), hides = "badge")
            .shouldContain("    showBadge: Boolean = true,\n")
    }

    @Test
    fun `a badge that nobody hides is always drawn 1`() {
        generated(listOf("count"), hides = null).shouldNotContain("showBadge")
    }

    @Test
    fun `a screen that shows the badge leaves it to the count, and one that hides it says so 1`() {
        screen(isHidden = false).shouldNotContain("showBadge")
        screen(isHidden = true).shouldContain("showBadge = false,")
    }

    /** The code of a screen with a copy of the bell, whose badge [isHidden] or not. */
    private fun screen(isHidden: Boolean): String {
        val main: String = bell(textsOf(listOf("count")))
        val says =
            """"copy": { "component": "Controls / bell", "group": "Controls", "properties": {} },
            "layoutItemHSizing": "fill","""
        val copy: String =
            main
                .replaceFirst("{", "{ $says")
                .replace(""""name": "badge",""", """"name": "badge", "hidden": $isHidden,""")
        val json =
            """
            {
              "screens": [
                {
                  "name": "Home [phone]", "screen": "Home", "width": "phone",
                  "root": {
                    "name": "Home [phone]", "type": "frame", "width": 390, "height": 800,
                    "layout": "flex", "layoutFlexDir": "column", "children": [$copy]
                  }
                }
              ],
              "components": { "Controls / bell": [$main] },
              "images": {}
            }
            """
        return PenpotScreensGenerator(
                screens = parsed(json),
                tokensJson = PenpotShownLayersTest.Tokens,
                apis = components(listOf("count"), hides = "badge").apis,
                packageName = "com.example.design",
                themeName = "Sample",
            )
            .generate()
            .also { it.drawingViolations.shouldBeEmpty() }
            .files
            .values
            .first { "fun HomeScreen(" in it }
    }

    /**
     * The file of a bell whose badge has [texts], and a screen that hides the layer [hides] of it.
     */
    private fun generated(texts: List<String>, hides: String?): String =
        components(texts, hides).files.map { it.content }.first { "fun Bell(" in it }

    private fun components(texts: List<String>, hides: String?): PenpotGeneratedComponents {
        val json =
            """{ "components": { "Controls / bell": [{ "properties": {}, "root": ${bell(textsOf(texts))} }] } }"""
        return PenpotComponentGenerator(
                sources = PenpotComponents.parse(json),
                tokens = PenpotTokens.parse(PenpotShownLayersTest.Tokens),
                config =
                    PenpotComponentsConfig(
                        packageName = "com.example.design",
                        themeName = "Sample",
                    ),
                screenHiddenLayers =
                    listOfNotNull(hides).map {
                        PenpotHiddenLayer("Controls / bell", emptyMap(), it)
                    },
            )
            .generate()
            .also { it.drawingViolations.shouldBeEmpty() }
    }

    private fun textsOf(names: List<String>): String = names.joinToString { name ->
        """
        {
          "name": "$name", "type": "text", "text": "3", "width": 100, "height": 20,
          "growType": "auto-height", "layoutItemHSizing": "fill", "layoutItemVSizing": "auto",
          "appliedTokens": { "fill": "color.text", "typography": "type.body" }
        }
        """
    }

    private fun bell(texts: String): String =
        """
        {
          "name": "bell", "type": "frame", "width": 100, "height": 40,
          "layout": "flex", "layoutFlexDir": "column", "layoutItemVSizing": "auto",
          "children": [
            {
              "name": "badge", "type": "frame", "width": 100, "height": 20,
              "layout": "flex", "layoutFlexDir": "column",
              "layoutItemHSizing": "fill", "layoutItemVSizing": "auto",
              "children": [$texts]
            }
          ]
        }
        """
}
