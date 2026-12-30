package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** The project says which theme takes the dark colors of Material, whatever its name is. */
internal class PenpotMaterial3DarkTest {

    @Test
    fun `the dark theme is the one that the project says 1`() {
        generate("Day", "Night", dark = PenpotMaterial3Dark.Themes(listOf(selection("Night"))))
            .run {
                shouldContain("            if (mode == SampleMode.Night) {\n")
                shouldContain("darkColorScheme(\n")
                shouldContain("lightColorScheme(\n")
            }
    }

    @Test
    fun `without a dark theme all of them are light 1`() {
        generate("Light", "Dark", dark = PenpotMaterial3Dark.None)
            .shouldNotContain("darkColorScheme")
    }

    @Test
    fun `several themes and nothing said fail with what to write 1`() {
        failure("Light", "Dark", dark = PenpotMaterial3Dark.Unsaid).run {
            shouldContain("as `onPrimary`")
            shouldContain("material3 { dark(group = \"…\", theme = \"…\") }")
            shouldContain("The themes are `Mode / Light`, `Mode / Dark`")
        }
    }

    @Test
    fun `one theme needs nothing 1`() {
        generate("Main", dark = PenpotMaterial3Dark.Unsaid).shouldContain("lightColorScheme(\n")
    }

    @Test
    fun `a theme that isn't in the design fails 1`() {
        failure("Day", "Night", dark = PenpotMaterial3Dark.Themes(listOf(selection("Dark"))))
            .shouldContain("The theme `Dark` of the group `Mode`")
    }

    private fun selection(theme: String) = PenpotThemeSelection(group = "Mode", theme = theme)

    private fun failure(vararg themes: String, dark: PenpotMaterial3Dark): String =
        shouldThrow<PenpotGenerationException> { generate(*themes, dark = dark) }.message.orEmpty()

    private fun generate(vararg themes: String, dark: PenpotMaterial3Dark): String =
        PenpotComposeGenerator(
                PenpotTokens.parse(tokens(themes.toList())),
                PenpotGeneratorConfig(
                    packageName = "com.example.design",
                    name = "Sample",
                    material3 = PenpotMaterial3Config(dark = dark),
                ),
            )
            .generate()
            .content

    /** A theme for each of the [names], with a color of Material. */
    private fun tokens(names: List<String>): String {
        val sets: String =
            names.joinToString("") {
                """"$it": { "color": { "primary": { "${'$'}type": "color", "${'$'}value": "#336699" } } },"""
            }
        val themes: String = names.joinToString { name ->
            """{ "id": "$name", "name": "$name", "group": "Mode", "selectedTokenSets": { "$name": "enabled" } }"""
        }
        val order: String = names.joinToString { "\"$it\"" }
        return """{ $sets "${'$'}themes": [$themes], "${'$'}metadata": { "tokenSetOrder": [$order] } }"""
    }
}
