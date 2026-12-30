package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.cli.CliTheme
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement

/** A theme that the screenshot tests draw in: the default one, or one with another value. */
internal data class PenpotTestTheme(
    /**
     * The theme of every group of the design, also of the ones that aren't compared: a group that
     * nobody says would be painted as the file has it, which isn't the default of the app.
     */
    val combination: List<CliTheme> = emptyList(),
    /** The value of each theme group that is compared, as `Mode` to `Dark`. */
    val modes: Map<String, String> = emptyMap(),
    /** The group and the value that tell it from the default theme; null for the default one. */
    val change: Pair<PenpotThemeGroup, PenpotTheme>? = null,
    /** The color around the components, as `#ffffff`. */
    val background: String = White,
) {
    /** Its name in the tests, as `Dark`; null for the default one. */
    val name: String? = change?.second?.entryName

    /** The file of a [picture] in this theme, as `inputs/tag/default.dark.png`. */
    fun picture(picture: String): String =
        if (name == null) picture
        else "${picture.removeSuffix(".png")}.${PenpotDesignJson.slug(name)}.png"

    /** What the pictures say of their theme. */
    fun json(): Map<String, JsonElement> =
        mapOf(
            "modes" to JsonObject(modes.mapValues { JsonPrimitive(it.value) }),
            "combination" to Json.encodeToJsonElement(combination),
            "background" to JsonPrimitive(background),
        )

    companion object {

        private const val White: String = "#ffffff"

        /**
         * The default theme and each other value of the theme [groups] with the rest as in the
         * default one, not all the combinations, which would be the same pictures many times. The
         * color around the components is the token [background].
         */
        fun of(
            themes: PenpotThemes,
            groups: List<String>,
            background: String?,
        ): List<PenpotTestTheme> {
            fun color(combination: PenpotThemeCombination): String {
                val token: String = background ?: return White
                return themes.colorOf(token, combination)
                    ?: penpotFail(
                        "`testing { background(\"$token\") }` is not an opaque color token"
                    )
            }
            val compared: List<PenpotThemeGroup> = groups.map { name ->
                themes.groups.firstOrNull { it.name == name }
                    ?: penpotFail(
                        "`testing { themes(\"$name\") }` is not a theme group of the Penpot " +
                            "tokens, which are ${themes.groupNames}"
                    )
            }
            val default: Map<String, String> = compared.associate {
                it.name to it.themes.first().name
            }
            // A design without themes has none to say
            fun of(combination: PenpotThemeCombination): List<CliTheme> =
                if (themes.isDesigned) combination.themes.map { CliTheme(it.group, it.name) }
                else emptyList()
            val others: List<PenpotTestTheme> = compared.flatMap { group ->
                group.themes.drop(1).map { theme ->
                    val combination: PenpotThemeCombination = themes.combinationWith(theme)
                    PenpotTestTheme(
                        combination = of(combination),
                        modes = default + (group.name to theme.name),
                        change = group to theme,
                        background = color(combination),
                    )
                }
            }
            return listOf(
                PenpotTestTheme(
                    combination = of(themes.default),
                    modes = default,
                    background = color(themes.default),
                )
            ) + others
        }
    }
}
