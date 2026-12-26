package com.javiersc.penpot.gradle.plugin.internal

import java.util.Properties

/**
 * The coordinates of the Compose libraries that the generated code uses, with the versions that the
 * plugin is built with.
 */
internal object PenpotLibraries {

    private val coordinates: Properties by lazy {
        Properties().apply {
            val resource: String = "libraries.properties"
            val stream =
                checkNotNull(PenpotLibraries::class.java.getResourceAsStream(resource)) {
                    "The Penpot plugin has no $resource"
                }
            stream.use(::load)
        }
    }

    private fun coordinate(key: String): String =
        checkNotNull(coordinates.getProperty(key)) { "The Penpot plugin has no library `$key`" }

    /**
     * The libraries of the generated theme, and, with [components], Haze, which draws the layer
     * blur of the generated components, MaterialKolor's palette, which reads the color of the
     * shadows of a photo, Calendar by Kizitonwose, which lays out and scrolls the days of the
     * calendars, and `kotlinx-datetime`, whose dates they take, and, with [images] or [screens],
     * Compose resources, which has the images of the components and decodes the photos of the
     * samples of the screens, and, with [screens], Navigation, which links them.
     */
    fun of(
        material3: Boolean,
        components: Boolean = false,
        images: Boolean = false,
        screens: Boolean = false,
    ): List<String> =
        listOfNotNull(
                "compose.runtime",
                "compose.foundation",
                "compose.ui",
                "compose.material3".takeIf { material3 },
                "haze".takeIf { components },
                "haze.blur".takeIf { components },
                "materialkolor.palette".takeIf { components },
                "calendar".takeIf { components },
                "datetime".takeIf { components },
                "compose.resources".takeIf { images || screens },
                "compose.navigation".takeIf { screens },
            )
            .map(::coordinate)

    /**
     * The libraries of the tests: the ones of Compose, whose tests wait with the coroutines, and
     * its resources, which they read from the disk.
     */
    fun ofTests(): List<String> =
        listOf("compose.ui.test", "compose.resources", "coroutines.test").map(::coordinate)
}
