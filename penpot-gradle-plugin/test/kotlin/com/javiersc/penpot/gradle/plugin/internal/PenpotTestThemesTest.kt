package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.cli.CliTheme
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import kotlin.test.Test

/** The themes that the pictures are painted in. */
internal class PenpotTestThemesTest {

    private fun theme(group: String, name: String): PenpotTheme =
        PenpotTheme(name = name, group = group, sets = emptyList())

    private fun combinations(themes: List<PenpotTheme>, groups: List<String>) =
        PenpotTestTheme.of(PenpotThemes(PenpotTokens(emptyMap(), themes)), groups, null).map {
            it.combination
        }

    @Test
    fun `a picture says the theme of every group, also of the ones that aren't compared 1`() {
        val themes: List<PenpotTheme> =
            listOf(
                theme("Mode", "Light"),
                theme("Mode", "Dark"),
                theme("Brand", "Blue"),
                theme("Brand", "Green"),
                theme("Density", "Cozy"),
            )
        combinations(themes, listOf("Mode", "Brand"))
            .shouldContainExactly(
                listOf(
                    CliTheme("Mode", "Light"),
                    CliTheme("Brand", "Blue"),
                    CliTheme("Density", "Cozy"),
                ),
                listOf(
                    CliTheme("Mode", "Dark"),
                    CliTheme("Brand", "Blue"),
                    CliTheme("Density", "Cozy"),
                ),
                listOf(
                    CliTheme("Mode", "Light"),
                    CliTheme("Brand", "Green"),
                    CliTheme("Density", "Cozy"),
                ),
            )
    }

    @Test
    fun `a design without themes has none to say 1`() {
        combinations(emptyList(), emptyList()).single().shouldBeEmpty()
    }
}
