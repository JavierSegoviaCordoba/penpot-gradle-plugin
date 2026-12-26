package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A theme that the screenshot tests draw in: the default one, or one with another value. */
internal data class PenpotTestTheme(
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
            "themes" to JsonArray(modes.map { (group, theme) -> JsonPrimitive("$group/$theme") }),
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
            val others: List<PenpotTestTheme> = compared.flatMap { group ->
                group.themes.drop(1).map { theme ->
                    PenpotTestTheme(
                        modes = default + (group.name to theme.name),
                        change = group to theme,
                        background = color(themes.combinationWith(theme)),
                    )
                }
            }
            return listOf(PenpotTestTheme(default, null, color(themes.default))) + others
        }
    }
}
