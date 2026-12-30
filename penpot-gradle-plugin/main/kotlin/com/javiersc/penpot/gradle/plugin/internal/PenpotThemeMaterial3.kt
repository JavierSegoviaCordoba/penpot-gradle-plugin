package com.javiersc.penpot.gradle.plugin.internal

/** The `MaterialTheme` with the tokens that match its slots, around the [content]. */
internal fun PenpotComposeGenerator.material3(
    material3: PenpotMaterial3Config,
    themeTokens: Map<PenpotThemeCombination, List<ThemeToken>>,
    content: String,
): String = buildString {
    imports += ThemeImports.MaterialTheme
    val reference: List<ThemeToken> = themeTokens.getValue(combinations.first())
    val colors: Map<String, Slot> =
        slots("color", "color", Material3ColorSlots, material3.colors, reference) {
            it.kind == ThemeKind.Color
        }
    val typography: Map<String, Slot> =
        slots(
            "typography",
            "typography",
            Material3TypographySlots,
            material3.typography,
            reference,
        ) {
            it.kind == ThemeKind.TextStyle
        }
    val shapes: Map<String, Slot> =
        slots("shape", "shape", Material3ShapeSlots, material3.shapes, reference) {
            it.kind == ThemeKind.Dp && it.token.type == "borderRadius"
        }
    fun Slot.read(): String = "${group.toCamelName().removeSurrounding("`")}.$property"
    fun Map<String, Slot>.keys(): String =
        values.map { it.group.toCamelName().removeSurrounding("`") }.distinct().joinToString()

    // The token groups can be `typography` or `shapes` too, so these names are prefixed.
    val arguments: MutableList<String> = mutableListOf()
    if (colors.isNotEmpty()) {
        imports += listOf(ThemeImports.LightColorScheme, ThemeImports.Remember)
        val darkThemes: List<Pair<PenpotThemeGroup, PenpotTheme>> =
            darkThemes(material3.dark, missing = Material3ColorSlots - colors.keys)
        val isDark: String =
            darkThemes.joinToString(" || ") { (group, theme) ->
                "${parameter(group)} == ${enumName(group)}.${themeEntry(theme)}"
            }
        val keys: String =
            (darkThemes.map { parameter(it.first) }.distinct() + colors.keys()).joinToString()
        fun StringBuilder.appendScheme(scheme: String, indent: String) {
            appendLine("$indent$scheme(")
            colors.forEach { (slot, source) ->
                appendLine("$indent    $slot = ${source.read()},")
            }
            appendLine("$indent)")
        }
        appendLine("        val materialColorScheme = remember($keys) {")
        if (darkThemes.isEmpty()) {
            appendScheme("lightColorScheme", indent = "            ")
        } else {
            imports += ThemeImports.DarkColorScheme
            appendLine("            if ($isDark) {")
            appendScheme("darkColorScheme", indent = "                ")
            appendLine("            } else {")
            appendScheme("lightColorScheme", indent = "                ")
            appendLine("            }")
        }
        appendLine("        }")
        arguments += "colorScheme = materialColorScheme"
    }
    if (typography.isNotEmpty()) {
        imports += listOf(ThemeImports.Typography, ThemeImports.Remember)
        appendLine("        val materialTypography = remember(${typography.keys()}) {")
        appendLine("            Typography(")
        typography.forEach { (slot, source) ->
            appendLine("                $slot = ${source.read()},")
        }
        appendLine("            )")
        appendLine("        }")
        arguments += "typography = materialTypography"
    }
    if (shapes.isNotEmpty()) {
        imports +=
            listOf(ThemeImports.Shapes, ThemeImports.RoundedCornerShape, ThemeImports.Remember)
        appendLine("        val materialShapes = remember(${shapes.keys()}) {")
        appendLine("            Shapes(")
        shapes.forEach { (slot, source) ->
            appendLine("                $slot = RoundedCornerShape(${source.read()}),")
        }
        appendLine("            )")
        appendLine("        }")
        arguments += "shapes = materialShapes"
    }
    if (content == "content()") {
        appendLine("        MaterialTheme(${arguments.joinToString()}) { content() }")
    } else {
        appendLine("        MaterialTheme(${arguments.joinToString()}) {")
        appendLine("            $content")
        appendLine("        }")
    }
}

/**
 * The themes that the project says are [dark]. With several themes, and slots that are [missing] in
 * the design, it has to say it: Material has other colors for them in a dark theme.
 */
private fun PenpotComposeGenerator.darkThemes(
    dark: PenpotMaterial3Dark,
    missing: List<String>,
): List<Pair<PenpotThemeGroup, PenpotTheme>> =
    when (dark) {
        is PenpotMaterial3Dark.None -> emptyList()
        is PenpotMaterial3Dark.Themes -> dark.themes.mapNotNull(::darkTheme)
        is PenpotMaterial3Dark.Unsaid -> {
            if (missing.isNotEmpty() && themeGroups.any { it.themes.size > 1 }) {
                problem(
                    "The design doesn't have ${missing.size} of the colors of Material, as " +
                        "`${missing.first()}`, and nothing says which theme takes its dark ones. " +
                        "Say it with `material3 { dark(group = \"…\", theme = \"…\") }`, or " +
                        "with `withoutDark()` if there is none. The themes are ${themeNames()}"
                )
            }
            emptyList()
        }
    }

private fun PenpotComposeGenerator.darkTheme(
    selection: PenpotThemeSelection
): Pair<PenpotThemeGroup, PenpotTheme>? {
    val group: PenpotThemeGroup? = themeGroups.firstOrNull { it.name == selection.group }
    val theme: PenpotTheme? = group?.themes?.firstOrNull { it.name == selection.theme }
    if (group == null || theme == null) {
        problem(
            "The theme `${selection.theme}` of the group `${selection.group}`, which " +
                "`material3 { dark() }` says, isn't in the design. Its themes are ${themeNames()}"
        )
        return null
    }
    return group to theme
}

private fun PenpotComposeGenerator.themeNames(): String = themeGroups.joinToString { group ->
    group.themes.joinToString { "`${group.name} / ${it.name}`" }
}
