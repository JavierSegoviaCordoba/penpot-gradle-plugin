package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlin.test.Test

internal class PenpotLibrariesTest {

    private fun List<String>.modules(): List<String> = map { it.substringBeforeLast(":") }

    @Test
    fun `the theme needs compose 1`() {
        PenpotLibraries.of(material3 = false)
            .modules()
            .shouldContainExactly(
                "org.jetbrains.compose.runtime:runtime",
                "org.jetbrains.compose.foundation:foundation",
                "org.jetbrains.compose.ui:ui",
            )
    }

    @Test
    fun `material 3, the components and the shadows from an image add their libraries 1`() {
        val libraries: List<String> =
            PenpotLibraries.of(material3 = true, components = true, shadowsFromImage = true)
        libraries
            .modules()
            .shouldContainExactly(
                "org.jetbrains.compose.runtime:runtime",
                "org.jetbrains.compose.foundation:foundation",
                "org.jetbrains.compose.ui:ui",
                "org.jetbrains.compose.material3:material3",
                "dev.chrisbanes.haze:haze",
                "dev.chrisbanes.haze:haze-blur",
                "com.materialkolor:material-kolor-palette",
            )
        libraries
            .all { it.split(":").size == 3 && it.substringAfterLast(":").isNotBlank() }
            .shouldBe(true)
    }
}
