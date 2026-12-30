package com.javiersc.penpot.gradle.plugin.internal.inspector

import com.javiersc.penpot.gradle.plugin.internal.PenpotGeneratedComponents
import com.javiersc.penpot.gradle.plugin.internal.PenpotOverlayKind
import com.javiersc.penpot.gradle.plugin.internal.storyGroup

/** The pieces of the generated code that the inspector knows, with their links. */
internal data class PenpotInspectorPieces(
    val components: List<Component> = emptyList(),
    val screens: List<Screen> = emptyList(),
) {
    /** A component by its composable [function], in the [group] of Penpot, empty without one. */
    data class Component(
        val function: String,
        val group: String,
        val penpot: String,
        val storybook: String?,
    )

    /** The board of [width] of the screen or the overlay [name], drawn by [function]. */
    data class Screen(
        val function: String,
        val name: String,
        val width: String,
        val isOverlay: Boolean,
        val penpot: String,
    )

    companion object {

        /**
         * The ones of the [components] of [packageName], and of the [screens] with their widths, as
         * they are in the Penpot [files] by id: the one of the [library], and the [screenFiles].
         */
        fun of(
            config: PenpotInspectorConfig,
            packageName: String,
            files: Map<String, PenpotFilePlaces>,
            library: String,
            screenFiles: List<String>,
            components: PenpotGeneratedComponents?,
            screens: Map<String, List<String>>,
        ): PenpotInspectorPieces {
            val addresses =
                PenpotInspectorAddresses(config.server, files, library, screens = screenFiles)
            return PenpotInspectorPieces(
                components =
                    components?.apis.orEmpty().map { (name, api) ->
                        Component(
                            function = api.function,
                            group = storyGroup(name).replace("/", " / "),
                            penpot = addresses.component(components?.calendars?.get(name) ?: name),
                            storybook =
                                config.storybook?.let {
                                    storyAddress(it, packageName, api.function)
                                },
                        )
                    },
                screens =
                    screens.flatMap { (name, widths) ->
                        val title: String = PenpotOverlayKind.title(name)
                        widths.map { width ->
                            Screen(
                                function = PenpotOverlayKind.function(name),
                                name = title,
                                width = width,
                                isOverlay = PenpotOverlayKind.isOverlay(name),
                                penpot = addresses.board(title, width),
                            )
                        }
                    },
            )
        }
    }
}
