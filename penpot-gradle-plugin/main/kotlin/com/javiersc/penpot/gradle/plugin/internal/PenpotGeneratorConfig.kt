package com.javiersc.penpot.gradle.plugin.internal

internal data class PenpotMaterial3Config(
    /** Penpot token name → Material slot, for the names that don't match by themselves. */
    val colors: Map<String, String> = emptyMap(),
    val typography: Map<String, String> = emptyMap(),
    val shapes: Map<String, String> = emptyMap(),
    val dark: PenpotMaterial3Dark = PenpotMaterial3Dark.Unsaid,
)

/** Which themes take the dark colors of Material in the slots that the design doesn't have. */
internal sealed interface PenpotMaterial3Dark {

    data object Unsaid : PenpotMaterial3Dark

    data object None : PenpotMaterial3Dark

    data class Themes(val themes: List<PenpotThemeSelection>) : PenpotMaterial3Dark
}

internal data class PenpotGeneratorConfig(
    val packageName: String,
    val name: String,
    /** `private`, `internal` or `public`: the visibility of the token values. */
    val tokenVisibility: String = "private",
    val material3: PenpotMaterial3Config? = null,
    /** If there are generated icons, which the theme reads as `SampleTheme.icon`. */
    val hasIcons: Boolean = false,
    /** If there are generated images, which the theme reads as `SampleTheme.image`. */
    val hasImages: Boolean = false,
    /**
     * The theme of Material 3, if some component is an official one in it: the theme also says the
     * active theme of its group, as `SampleTheme.style`.
     */
    val material3Theme: PenpotThemeSelection? = null,
)

internal data class PenpotGeneratedCode(
    val fileName: String,
    val content: String,
    val warnings: List<String>,
)

/** What is wrong in the design, each problem in [messages]. */
internal class PenpotGenerationException(val messages: List<String>) :
    RuntimeException(
        messages.singleOrNull()
            ?: messages.joinToString("\n", prefix = "${messages.size} problems:\n") { "  - $it" }
    ) {
    constructor(message: String) : this(listOf(message))
}

internal fun penpotFail(message: String): Nothing = throw PenpotGenerationException(message)
