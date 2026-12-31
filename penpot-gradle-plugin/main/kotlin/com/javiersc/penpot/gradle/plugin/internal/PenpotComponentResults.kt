package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentsConfig.Companion.isIn

internal data class PenpotComponentsConfig(
    val packageName: String,
    /** The theme name, as `Sample` for `SampleTheme`, which the components read the tokens from. */
    val themeName: String,
    /**
     * The components to generate, by Penpot name (`Inputs & controls / tag`) or by group (`Inputs &
     * controls`); all of them when it is empty.
     */
    val includes: List<String> = emptyList(),
    /**
     * The components not to generate nor report, by Penpot name or group, even if [includes] has
     * them.
     */
    val excludes: List<String> = emptyList(),
    /** The group of the icons, the first part of their Penpot names. */
    val iconsGroup: String = PenpotComponents.DefaultIconsGroup,
    /** The group of the images, the first part of their Penpot names. */
    val imagesGroup: String = PenpotComponents.DefaultImagesGroup,
    /**
     * The theme of Material 3, as `Material` of `Style`: the native components are the official
     * ones in it, and the design in the others.
     */
    val material3Theme: PenpotThemeSelection? = null,
    /** The class of the resources of Compose with the images, null if they are in the code. */
    val resources: PenpotResources? = null,
    /** The fonts of the project, which say where the letters rest. */
    val fonts: PenpotFonts = PenpotFonts(),
    /** Whether the components are stories of Storybook. */
    val storybook: Boolean = false,
    /** Whether the components and the screens tell the inspector of the design where they are. */
    val inspector: Boolean = false,
) {
    fun includes(name: String): Boolean = includes.isEmpty() || includes.any { name.isIn(it) }

    fun excludes(name: String): Boolean = excludes.any { name.isIn(it) }

    /** If the component with the Penpot name [name] is included and isn't excluded. */
    fun generates(name: String): Boolean = includes(name) && !excludes(name)

    /**
     * The theme of Material 3, or null if no generated component of [components] is an official one
     * in it.
     */
    fun material3ThemeOf(components: List<PenpotComponent>): PenpotThemeSelection? =
        material3Theme?.takeIf {
            components.any { component ->
                generates(component.name) &&
                    component.facts.material != null &&
                    component.variants.none { it.facts.isCustom }
            }
        }

    companion object {
        /** If a Penpot name is [pattern], or is in the group [pattern]. */
        fun String.isIn(pattern: String): Boolean {
            val trimmed: String = pattern.trim()
            return this == trimmed || startsWith("$trimmed / ")
        }
    }
}

internal data class PenpotGeneratedFile(val fileName: String, val content: String)

/** The rules a Penpot component must follow to be generated. */
internal enum class PenpotComponentRule(val description: String) {
    Lists("a list is said in the board of its items"),
    Names("parameters come from layer names, so they must be named"),
    Sizes("fixed sizes must be fill, hug or a sizing token"),
    Tokens("values must be bound to tokens"),
    Variants("variants are visual; pressed and hover are Compose behaviour"),
    Blueprint(
        "what Penpot Blueprint says of a component can be done, and is the same in every variant"
    ),
    Overrides("copies can't override the style of their component"),
    Icons("an icon has one color, the one of each copy, and one drawing"),
    Layers("vectors are icons or images"),
    Material("a component with `native: material` has what the official one needs"),
    Layout("layers are in a layout, or at the edge or the center of their constraints"),
    Unsupported("not supported yet"),
}

/** A problem of a variant of a component, in its layer by the names of the ones around it. */
internal data class Problem(
    val rule: PenpotComponentRule,
    val message: String,
    val layer: List<String>,
)

/** Why a component is not generated: [message] says where and how to fix it. */
internal data class PenpotComponentViolation(
    val component: String,
    val rule: PenpotComponentRule,
    val message: String,
    /** The names of the layers down to the one that breaks the rule, empty for the root board. */
    val layer: List<String> = emptyList(),
    /** The component whose own violations are the cause of this one, null for a real one. */
    val cause: String? = null,
) {
    override fun toString(): String = "$component: $message"
}

internal data class PenpotGeneratedComponents(
    val files: List<PenpotGeneratedFile>,
    /** The files of the images for the directory `drawable` of the resources of Compose. */
    val drawables: List<PenpotGeneratedFile> = emptyList(),
    /** The ones of [files] that the screens use too. */
    val sharedFiles: Set<PenpotSharedFile> = emptySet(),
    /** The Penpot names of the generated components. */
    val generated: List<String>,
    /** The Penpot names of the excluded components, which are not generated nor reported. */
    val excluded: List<String> = emptyList(),
    /**
     * The Penpot names of the icons and the images that say, in every variant, that they are
     * `custom`: they are not generated nor reported as violations.
     */
    val skipped: List<String> = emptyList(),
    /** The Penpot names of the components written by hand, with what each one is, as `heatmap`. */
    val custom: Map<String, String> = emptyMap(),
    /** The Penpot names of the bars of the system, which a screen only leaves the space of. */
    val systemBars: List<String> = emptyList(),
    val violations: List<PenpotComponentViolation>,
    val warnings: List<String>,
    /** How the code reads each icon from the theme, as `icon.home`. */
    val icons: List<String> = emptyList(),
    /** How the code reads each image from the theme, as `image.google`. */
    val images: List<String> = emptyList(),
    /** The components that are an official one of Material 3 in its theme. */
    val officials: List<PenpotOfficialComponent> = emptyList(),
    /** How to call the composable of each generated component, by Penpot name. */
    val apis: Map<String, PenpotComponentApi> = emptyMap(),
    /**
     * The component of Penpot that a calendar is drawn in, for the ones that are one of its sizes:
     * see [PenpotCalendarSizes].
     */
    val calendars: Map<String, String> = emptyMap(),
    /** What the code doesn't have by decision, by its kind: see [PenpotScreenNotes]. */
    val notes: Map<String, List<String>> = emptyMap(),
)
