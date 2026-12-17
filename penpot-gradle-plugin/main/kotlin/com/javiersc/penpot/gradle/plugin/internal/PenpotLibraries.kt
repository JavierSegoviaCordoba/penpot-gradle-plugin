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
     * blur of the generated components, and, with [shadowsFromImage], MaterialKolor's palette,
     * which reads the color of the shadows of a photo.
     */
    fun of(
        material3: Boolean,
        components: Boolean = false,
        shadowsFromImage: Boolean = false,
    ): List<String> =
        listOfNotNull(
                "compose.runtime",
                "compose.foundation",
                "compose.ui",
                "compose.material3".takeIf { material3 },
                "haze".takeIf { components },
                "haze.blur".takeIf { components },
                "materialkolor.palette".takeIf { shadowsFromImage },
            )
            .map(::coordinate)
}
