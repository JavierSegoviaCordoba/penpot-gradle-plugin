package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * Generates one Kotlin file with the Compose theme of a Penpot file:
 * - the token values, `private` by default, named by set and token (`ColorLightColorPrimary`). One
 *   that references a token of the themes of another group, as a token of a `Style` theme with a
 *   color of the `Mode` ones, is a function of them;
 * - one class per token group (`SampleColor`), with one instance per combination of the themes that
 *   change it;
 * - one enum per Penpot theme group (`SampleMode`);
 * - a `SampleTheme` object to read them (`SampleTheme.color.primary`), and a `SampleTheme {}`
 *   composable that provides them, with one parameter per theme group and one `FontFamily`
 *   parameter per font family;
 * - with Material 3, the composable also provides `MaterialTheme` from the matching tokens.
 */
internal class PenpotComposeGenerator(
    internal val tokens: PenpotTokens,
    internal val config: PenpotGeneratorConfig,
) {
    internal val warnings: MutableList<String> = mutableListOf()
    internal val imports: MutableSet<String> = sortedSetOf()

    /** What is wrong in the tokens, by what it is of, as each combination of the themes has it. */
    internal val problems: MutableMap<String, String> = linkedMapOf()

    internal val name: String = config.name.toPascalName()
    internal val fontsClass: String = "${name}FontFamilies"
    internal val shadowLayersClass: String = "${name}ShadowLayers"
    internal val lineHeightStyle: String = "${name}LineHeightStyle"
    internal val lineHeightFunction: String = "${config.name.toCamelName()}LineHeight"

    /** The Kotlin type of a token of this kind, with the theme's name for its own classes. */
    internal val ThemeKind.type: String
        get() = if (this == ThemeKind.ShadowLayers) shadowLayersClass else kotlinType

    internal val allTokens: List<PenpotToken> = tokens.sets.values.flatten()

    internal val themes: PenpotThemes = PenpotThemes(tokens)

    internal val themeGroups: List<PenpotThemeGroup> = themes.groups

    internal val combinations: List<PenpotThemeCombination> = themes.combinations

    /** The theme group whose active theme can be read, as `SampleTheme.style`. */
    internal val activeGroup: PenpotThemeGroup? = config.material3Theme?.let(themes::group)

    /**
     * The kind of [token]: of its type, but a shadow that needs several layers in some theme is a
     * [ThemeKind.ShadowLayers] in all of them, as a Compose `Shadow` is a single one.
     */
    internal fun kindOf(token: PenpotToken): ThemeKind? {
        val kind: ThemeKind? = ThemeKind.of(token.type)
        return if (kind == ThemeKind.Shadow && token.name in themes.layeredShadows)
            ThemeKind.ShadowLayers
        else kind
    }

    internal val families: Map<String, String> by lazy {
        val names: List<String> = allTokens.flatMap { token ->
            when (token.type) {
                "fontFamilies" -> listOfNotNull(familyNameOrNull(token.value))
                "typography" ->
                    listOfNotNull(
                        (token.value as? JsonObject)?.get("fontFamilies")?.let(::familyNameOrNull)
                    )
                else -> emptyList()
            }
        }
        names.distinct().sorted().associateWith { it.toCamelName() }
    }

    /** The theme of the tokens. It fails with everything that is wrong in them. */
    fun generate(): PenpotGeneratedCode {
        val themeTokens: Map<PenpotThemeCombination, List<ThemeToken>> =
            combinations.associateWith(::themeTokens)
        val groups: Map<String, Map<String, ThemeKind>> = checkGroups(themeTokens)
        if (groups.isEmpty()) problem("The Penpot file has no tokens that Compose can use")
        val folders: List<ThemeTokenFolder> = groups.mapNotNull { (group, properties) ->
            attempt { PenpotTokenFolder.of(name, group, properties) }
        }
        checkNames(groups, folders)
        folders.flatMap { it.all() }.forEach(::checkSlots)
        if (problems.isEmpty()) {
            val code: PenpotGeneratedCode? = attempt { code(themeTokens, groups, folders) }
            if (code != null && problems.isEmpty()) return code
        }
        // The code stops at the first wrong value, so each token is read alone to find all of them
        themeTokens.values.flatten().forEach { themeToken ->
            resolving.clear()
            attempt { read(themeToken.token, themeToken.kind, ThemeScope()) }
        }
        throw PenpotGenerationException(problems.values.distinct())
    }

    /** Keeps a problem of [subject], which each combination of the themes can find again. */
    internal fun problem(message: String, subject: String = message) {
        problems.putIfAbsent(subject, message)
    }

    /** What [block] gives, or null, keeping its problem, if it fails. */
    internal fun <T : Any> attempt(block: () -> T): T? =
        try {
            block()
        } catch (exception: PenpotGenerationException) {
            exception.messages.forEach { problem(it) }
            null
        }

    internal fun code(
        themeTokens: Map<PenpotThemeCombination, List<ThemeToken>>,
        groups: Map<String, Map<String, ThemeKind>>,
        folders: List<ThemeTokenFolder>,
    ): PenpotGeneratedCode {
        // Top-level values initialize in file order, so the token values go before the theme
        // instances that read them, and each token value after the ones it references.
        val classInstances: Map<String, ThemeClassInstances> =
            groups.keys.zip(folders).toMap().mapValues { (group, folder) ->
                val tokens: Map<PenpotThemeCombination, List<ThemeToken>> =
                    themeTokens.mapValues { (_, list) ->
                        list.filter { it.group == group }
                    }
                classInstances(folder, tokens)
            }
        val instances: String = buildString { appendInstances(classInstances) }
        val body: String = buildString {
            appendThemeObject(groups)
            appendThemeEnums()
            appendTheme(themeTokens, classInstances)
            appendGroupClasses(folders)
            appendLocals(groups)
            if (families.isNotEmpty()) appendFontsClass()
            appendBases()
            if (ThemeImports.LineHeightStyle in imports) appendLineHeightStyle()
            if (ThemeImports.RoundToInt in imports) appendLineHeightFunction()
            append(instances)
        }

        val content: String = buildString {
            appendLine(
                "// Generated by the Penpot Gradle plugin from the Penpot tokens. Do not edit it."
            )
            appendLine()
            if (config.packageName.isNotBlank()) {
                appendLine("package ${config.packageName}")
                appendLine()
            }
            imports.forEach { appendLine("import $it") }
            appendLine()
            append(body)
        }
        return PenpotGeneratedCode(
            fileName = "${name}Theme.kt",
            content = content.trimEnd() + "\n",
            warnings = warnings.toList(),
        )
    }

    /**
     * Penpot draws the text as CSS: the space of its line height is half above and half below each
     * line. Compose cuts it above the first line and below the last one by default, and a text has
     * at least the height of its font.
     */
    internal fun StringBuilder.appendLineHeightStyle() {
        appendLine("private val $lineHeightStyle: LineHeightStyle = LineHeightStyle(")
        appendLine("    alignment = LineHeightStyle.Alignment.Center,")
        appendLine("    trim = LineHeightStyle.Trim.None,")
        appendLine(")")
        appendLine()
    }

    /**
     * The line height of a typography whose font size or line height references other tokens,
     * rounded to whole pixels as Penpot lays out each line: see [lineHeight].
     */
    internal fun StringBuilder.appendLineHeightFunction() {
        appendLine(
            "/** [lineHeight] in whole pixels of [fontSize], as Penpot lays out each line, relative to it. */"
        )
        appendLine(
            "private fun $lineHeightFunction(fontSize: TextUnit, lineHeight: TextUnit): TextUnit ="
        )
        appendLine(
            "    if (lineHeight.isEm && fontSize.isSp) ((fontSize.value * lineHeight.value).roundToInt() / fontSize.value).em else lineHeight"
        )
        appendLine()
    }

    internal val warnedTypes: MutableSet<String> = mutableSetOf()

    /** The folder, or for one that shares its class, the pattern of all of them. */
    internal fun ThemeTokenFolder.sharedName(): String =
        if (isShared) "${path.dropLast(1).joinToString(".")}.*" else name

    internal fun StringBuilder.appendThemeObject(groups: Map<String, Map<String, ThemeKind>>) {
        imports += listOf(ThemeImports.Composable, ThemeImports.ReadOnlyComposable)
        val example: String = "${name}Theme.${groupProperty(groups.keys.first())}"
        appendLine("/** The tokens of the theme that `${name}Theme {}` provides, as `$example`. */")
        appendLine("public object ${name}Theme {")
        groups.keys.forEach { group ->
            appendLine()
            appendLine("    public val ${groupProperty(group)}: ${groupClass(group)}")
            appendLine("        @Composable @ReadOnlyComposable get() = ${local(group)}.current")
        }
        activeGroup?.let { group ->
            appendLine()
            appendLine("    /** The active `${group.name}` theme. */")
            appendLine("    public val ${parameter(group)}: ${enumName(group)}")
            appendLine(
                "        @Composable @ReadOnlyComposable get() = Local${enumName(group)}.current"
            )
        }
        if (config.hasIcons) {
            appendLine()
            appendLine("    /** The icons of the design, black to be tinted. */")
            appendLine("    public val icon: ${name}Icons")
            appendLine("        get() = ${name}Icons")
        }
        if (config.hasImages) {
            appendLine()
            appendLine("    /** The images of the design, in their own colors. */")
            appendLine("    public val image: ${name}Images")
            appendLine("        get() = ${name}Images")
        }
        appendLine("}")
        appendLine()
    }

    internal fun StringBuilder.appendThemeEnums() {
        themeGroups.forEach { group ->
            val what: String =
                if (group.name.isEmpty()) "The $name themes" else "The $name `${group.name}` themes"
            appendLine("/** $what, as Penpot names them. */")
            appendLine("public enum class ${enumName(group)} {")
            group.themes.forEach { appendLine("    ${themeEntry(it)},") }
            appendLine("}")
            appendLine()
        }
    }

    internal fun PenpotThemeGroup.isLightDark(): Boolean =
        themes.map { it.name.lowercase() }.toSet() == setOf("light", "dark")

    internal fun StringBuilder.appendTheme(
        themeTokens: Map<PenpotThemeCombination, List<ThemeToken>>,
        classInstances: Map<String, ThemeClassInstances>,
    ) {
        imports += listOf(ThemeImports.Composable, ThemeImports.CompositionLocalProvider)
        val parameters: String = themeGroups.joinToString(" and ") { "[${parameter(it)}]" }
        appendLine("/**")
        appendLine(
            " * Provides the $name tokens of $parameters to [content], read with `${name}Theme`."
        )
        if (families.isNotEmpty()) {
            appendLine(" *")
            appendLine(" * Penpot only knows the font family names, so each family is a parameter.")
            appendLine(" *")
            families.forEach { (family, parameter) ->
                appendLine(" * @param $parameter the `$family` font family.")
            }
        }
        appendLine(" */")
        appendLine("@Composable")
        appendLine("public fun ${name}Theme(")
        families.forEach { (_, parameter) ->
            imports += ThemeImports.FontFamily
            appendLine("    $parameter: FontFamily,")
        }
        themeGroups.forEach { group ->
            appendLine("    ${parameter(group)}: ${enumName(group)} = ${defaultOf(group)},")
        }
        appendLine("    content: @Composable () -> Unit,")
        appendLine(") {")
        if (families.isNotEmpty()) {
            imports += ThemeImports.Remember
            val arguments: String = families.values.joinToString { "$it = $it" }
            appendLine(
                "    val fontFamilies: $fontsClass = remember(${families.values.joinToString()}) {"
            )
            appendLine("        $fontsClass($arguments)")
            appendLine("    }")
        }
        classInstances.forEach { (group, instances) ->
            val local: String = groupProperty(group).removeSurrounding("`")
            val type: String = groupClass(group)
            fun value(indent: String): String =
                selection(instances.relevant, indent) { selected ->
                    val instance: ThemeInstance = instances.instances.getValue(selected)
                    val arguments: List<String> =
                        instance.groups.map { parameter(themeGroups[it]) } +
                            listOfNotNull("fontFamilies".takeIf { instance.fonts })
                    if (instance.isFunction) "${kotlinName(instance)}(${arguments.joinToString()})"
                    else instance.name
                }
            val all: Collection<ThemeInstance> = instances.instances.values
            if (all.any { it.isFunction }) {
                imports += ThemeImports.Remember
                val groupKeys: List<String> =
                    (instances.relevant + all.flatMap { it.groups }).distinct().sorted().map {
                        parameter(themeGroups[it])
                    }
                val keys: List<String> =
                    groupKeys + listOfNotNull("fontFamilies".takeIf { all.any { it.fonts } })
                appendLine("    val $local: $type = remember(${keys.joinToString()}) {")
                appendLine("        ${value(indent = "        ")}")
                appendLine("    }")
            } else {
                appendLine("    val $local: $type = ${value(indent = "    ")}")
            }
        }
        appendLine("    CompositionLocalProvider(")
        classInstances.keys.forEach { group ->
            appendLine(
                "        ${local(group)} provides ${groupProperty(group).removeSurrounding("`")},"
            )
        }
        activeGroup?.let { appendLine("        Local${enumName(it)} provides ${parameter(it)},") }
        appendLine("    ) {")
        val content: String = appendTextSelection(classInstances.keys, themeTokens)
        val material3: PenpotMaterial3Config? = config.material3
        if (material3 != null) appendMaterial3(material3, themeTokens, content)
        else appendLine("        $content")
        appendLine("    }")
        appendLine("}")
        appendLine()
    }

    /**
     * The colors of the selected text of the tokens `color.selection`, its background, and
     * `color.selection-handle`, its handles, or the ones of Compose without them; and the call of
     * the content with them. They go inside `MaterialTheme`, which has its own.
     */
    internal fun StringBuilder.appendTextSelection(
        groups: Set<String>,
        themeTokens: Map<PenpotThemeCombination, List<ThemeToken>>,
    ): String {
        val colors: Set<String> =
            themeTokens
                .getValue(combinations.first())
                .filter { it.group == ColorGroup && it.kind == ThemeKind.Color }
                .map { it.property }
                .toSet()
        if (ColorGroup !in groups || SelectionColor !in colors) return "content()"
        imports +=
            listOf(
                ThemeImports.Remember,
                ThemeImports.LocalTextSelection,
                ThemeImports.TextSelection,
            )
        val color: String = groupProperty(ColorGroup)
        val handle: String =
            if (SelectionHandleColor in colors) "$color.$SelectionHandleColor"
            else "$color.$SelectionColor.copy(alpha = 1f)"
        appendLine("        val textSelectionColors = remember($color) {")
        appendLine("            TextSelectionColors(")
        appendLine("                handleColor = $handle,")
        appendLine("                backgroundColor = $color.$SelectionColor,")
        appendLine("            )")
        appendLine("        }")
        return "CompositionLocalProvider(LocalTextSelectionColors provides textSelectionColors, " +
            "content = content)"
    }

    internal fun StringBuilder.appendGroupClasses(folders: List<ThemeTokenFolder>) {
        imports += ThemeImports.Immutable
        val all: List<ThemeTokenFolder> = folders.flatMap { it.all() }
        all.distinctBy { it.className }
            .sortedBy { it.className }
            .forEach { folder ->
                val shared: String = folder.sharedName()
                appendLine(
                    if (shared == folder.name) "/** The `$shared` tokens of a $name theme. */"
                    else
                        "/** The tokens of each folder of `${shared.removeSuffix(".*")}` in a " +
                            "$name theme, as `${folder.name}`. */"
                )
                appendLine("@Immutable")
                appendLine("public class ${folder.className} internal constructor(")
                folder.tokens.forEach { (property, kind) ->
                    importsFor(kind)
                    appendLine("    public val $property: ${kind.type},")
                }
                folder.folders.forEach { (property, inside) ->
                    appendLine("    public val $property: ${inside.className},")
                }
                appendLine(")")
                appendLine()
            }
        if (all.any { ThemeKind.ShadowLayers in it.tokens.values }) appendShadowLayersClass()
    }

    internal fun StringBuilder.appendShadowLayersClass() {
        imports += listOf(ThemeImports.Immutable, ThemeImports.Shadow)
        appendLine("/**")
        appendLine(" * A $name shadow of several layers, in Penpot's order, the top one first: the")
        appendLine(
            " * [drop] shadows, drawn with `Modifier.dropShadow`, and the [inner] ones, drawn"
        )
        appendLine(
            " * with `Modifier.innerShadow`. Draw each list from its last layer to its first."
        )
        appendLine(" */")
        appendLine("@Immutable")
        appendLine("public class $shadowLayersClass internal constructor(")
        appendLine("    public val drop: List<Shadow>,")
        appendLine("    public val inner: List<Shadow>,")
        appendLine(")")
        appendLine()
    }

    internal fun StringBuilder.appendInstances(classInstances: Map<String, ThemeClassInstances>) {
        fun append(instances: ThemeClassInstances) {
            // The values initialize in order, so the ones that others read go first
            instances.inside.forEach(::append)
            val type: String = instances.type
            instances.instances.values.forEach { instance ->
                appendLine("${signature(instance, visibility = "private", type = type)} $type(")
                append(instance.arguments)
                appendLine(")")
                appendLine()
            }
        }
        classInstances.values.forEach(::append)
    }

    internal fun StringBuilder.appendLocals(groups: Map<String, Map<String, ThemeKind>>) {
        imports +=
            listOf(ThemeImports.ProvidableCompositionLocal, ThemeImports.StaticCompositionLocalOf)
        groups.keys.forEach { group ->
            val type: String = groupClass(group)
            appendLine("private val ${local(group)}: ProvidableCompositionLocal<$type> =")
            appendLine(
                "    staticCompositionLocalOf { error(\"Wrap the content in ${name}Theme {} to read $type\") }"
            )
            appendLine()
        }
        activeGroup?.let { group ->
            val type: String = enumName(group)
            appendLine("private val Local$type: ProvidableCompositionLocal<$type> =")
            appendLine(
                "    staticCompositionLocalOf { error(\"Wrap the content in ${name}Theme {} to read $type\") }"
            )
            appendLine()
        }
    }

    internal fun StringBuilder.appendFontsClass() {
        imports += ThemeImports.FontFamily
        val visibility: String = config.tokenVisibility
        appendLine("$visibility class $fontsClass(")
        families.values.forEach { appendLine("    public val $it: FontFamily,") }
        appendLine(")")
        appendLine()
    }

    /**
     * The token values that the themes use, and the ones they reference, in Penpot's order, but
     * each one after the ones it reads.
     */
    internal fun StringBuilder.appendBases() {
        val appended: MutableSet<ThemeDeclaration> = mutableSetOf()
        fun appendInOrder(declaration: ThemeDeclaration) {
            if (!appended.add(declaration)) return
            declaration.references.forEach(::appendInOrder)
            val type: String = declaration.kind.type
            appendLine(signature(declaration, declaration.visibility, type))
            appendLine("    ${declaration.expression}")
            appendLine()
        }
        allTokens.mapNotNull { declarations[it] }.forEach(::appendInOrder)
    }

    internal val declarations: MutableMap<PenpotToken, ThemeDeclaration> = mutableMapOf()

    internal val resolving: MutableList<PenpotToken> = mutableListOf()

    internal val selectors: MutableMap<Pair<PenpotReference, ThemeKind>, ThemeDeclaration> =
        mutableMapOf()

    internal fun JsonElement.text(what: String): String =
        (this as? JsonPrimitive)?.contentOrNull?.trim()
            ?: themeFail("The value of `$what` is not a single value: $this")

    internal fun Double.literal(): String =
        if (this % 1.0 == 0.0 && kotlin.math.abs(this) < Int.MAX_VALUE) "${toInt()}"
        else toBigDecimal().stripTrailingZeros().toPlainString()

    internal val JsonObject.isInset: Boolean
        get() = (this["inset"] as? JsonPrimitive)?.booleanOrNull == true

    internal fun StringBuilder.appendMaterial3(
        material3: PenpotMaterial3Config,
        themeTokens: Map<PenpotThemeCombination, List<ThemeToken>>,
        content: String,
    ) {
        imports += ThemeImports.MaterialTheme
        val reference: List<ThemeToken> = themeTokens.getValue(combinations.first())
        val colors: Map<String, Slot> =
            slots("color", "color", Material3ColorSlots, material3.colors, reference) {
                it.kind == ThemeKind.Color
            }
        val typography: Map<String, Slot> =
            slots("typography", "type", Material3TypographySlots, material3.typography, reference) {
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
                themeGroups.flatMap { group ->
                    group.themes
                        .filter { it.name.contains("dark", ignoreCase = true) }
                        .map { group to it }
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
}

/** `#RGB`, `#RRGGBB`, `#RRGGBBAA`, `rgb(r, g, b)` and `rgba(r, g, b, a)`, as `0xAARRGGBB`. */
internal fun parseColorOrNull(text: String): Long? {
    val value: String = text.trim()
    if (value.startsWith("#")) {
        val hex: String = value.removePrefix("#")
        val full: String =
            when (hex.length) {
                3,
                4 -> hex.map { "$it$it" }.joinToString("")
                6,
                8 -> hex
                else -> return null
            }
        val rgb: Long = full.take(6).toLongOrNull(16) ?: return null
        val alpha: Long =
            if (full.length == 8) full.substring(6).toLongOrNull(16) ?: return null else 0xFF
        return (alpha shl 24) or rgb
    }
    val match: MatchResult =
        Regex(
                """^rgba?\(\s*([^,\s]+)\s*,\s*([^,\s]+)\s*,\s*([^,\s)]+)\s*(?:,\s*([^,\s)]+)\s*)?\)$"""
            )
            .find(value) ?: return null
    val channels: List<Long> =
        match.groupValues.subList(1, 4).map { it.toDoubleOrNull()?.toLong() ?: return null }
    if (channels.any { it !in 0..255 }) return null
    val alphaText: String = match.groupValues[4]
    val alpha: Long =
        if (alphaText.isEmpty()) 0xFF
        else {
            val fraction: Double =
                if (alphaText.endsWith("%"))
                    (alphaText.removeSuffix("%").toDoubleOrNull() ?: return null) / 100
                else alphaText.toDoubleOrNull() ?: return null
            kotlin.math.round(fraction.coerceIn(0.0, 1.0) * 255).toLong()
        }
    return (alpha shl 24) or (channels[0] shl 16) or (channels[1] shl 8) or channels[2]
}
