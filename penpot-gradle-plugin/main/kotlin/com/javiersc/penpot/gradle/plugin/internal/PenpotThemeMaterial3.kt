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
        val darkThemes: List<Pair<PenpotThemeGroup, PenpotTheme>> = themeGroups.flatMap { group ->
            group.themes.filter { it.name.contains("dark", ignoreCase = true) }.map { group to it }
        }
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
