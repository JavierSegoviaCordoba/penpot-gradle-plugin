package com.javiersc.penpot.gradle.plugin.internal

import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

internal data class PenpotMaterial3Config(
    /** Penpot token name → Material slot, for the names that don't match by themselves. */
    val colors: Map<String, String> = emptyMap(),
    val typography: Map<String, String> = emptyMap(),
    val shapes: Map<String, String> = emptyMap(),
)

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

private fun fail(message: String): Nothing = penpotFail(message)

/** What a Penpot token becomes in Compose. */
private enum class Kind(val kotlinType: String, val slots: Int = 1) {
    Color("Color", slots = 2),
    Dp("Dp"),
    Sp("TextUnit", slots = 2),
    FontWeight("FontWeight"),
    FontFamily("FontFamily"),
    TextUnit("TextUnit", slots = 2),
    Float("Float"),
    TextStyle("TextStyle"),
    Shadow("Shadow"),
    /** A shadow of several layers, the theme's `ShadowLayers` class, as `SampleShadowLayers`. */
    ShadowLayers("ShadowLayers"),
    TextDecoration("TextDecoration");

    companion object {
        fun of(type: String): Kind? =
            when (type) {
                "color" -> Color
                "spacing",
                "sizing",
                "dimension",
                "borderRadius",
                "borderWidth" -> Dp
                "fontSizes" -> Sp
                "fontWeights" -> FontWeight
                "fontFamilies" -> FontFamily
                "letterSpacing",
                "lineHeights" -> TextUnit
                "opacity",
                "number",
                "rotation" -> Float
                "typography" -> TextStyle
                "shadow" -> Shadow
                "textDecoration" -> TextDecoration
                else -> null
            }
    }
}

/** The most slots of the parameters of a constructor in the JVM, see [Kind.slots]. */
private const val MaxSlots: Int = 255

/** The slots of `this`, and of the parameter that Kotlin adds with inline classes. */
private const val OwnSlots: Int = 2

/** The group of the colors, and the ones of the selected text. */
private const val ColorGroup: String = "color"
private const val SelectionColor: String = "selection"
private const val SelectionHandleColor: String = "selectionHandle"

private object Imports {
    const val TextSelection = "androidx.compose.foundation.text.selection.TextSelectionColors"
    const val LocalTextSelection =
        "androidx.compose.foundation.text.selection.LocalTextSelectionColors"
    const val Color = "androidx.compose.ui.graphics.Color"
    const val Shadow = "androidx.compose.ui.graphics.shadow.Shadow"
    const val Dp = "androidx.compose.ui.unit.Dp"
    const val DpExt = "androidx.compose.ui.unit.dp"
    const val DpOffset = "androidx.compose.ui.unit.DpOffset"
    const val TextUnit = "androidx.compose.ui.unit.TextUnit"
    const val Sp = "androidx.compose.ui.unit.sp"
    const val Em = "androidx.compose.ui.unit.em"
    const val FontWeight = "androidx.compose.ui.text.font.FontWeight"
    const val FontFamily = "androidx.compose.ui.text.font.FontFamily"
    const val TextStyle = "androidx.compose.ui.text.TextStyle"
    const val TextDecoration = "androidx.compose.ui.text.style.TextDecoration"
    const val LineHeightStyle = "androidx.compose.ui.text.style.LineHeightStyle"
    const val RoundToInt = "kotlin.math.roundToInt"
    const val Composable = "androidx.compose.runtime.Composable"
    const val CompositionLocalProvider = "androidx.compose.runtime.CompositionLocalProvider"
    const val Immutable = "androidx.compose.runtime.Immutable"
    const val ProvidableCompositionLocal = "androidx.compose.runtime.ProvidableCompositionLocal"
    const val ReadOnlyComposable = "androidx.compose.runtime.ReadOnlyComposable"
    const val Remember = "androidx.compose.runtime.remember"
    const val StaticCompositionLocalOf = "androidx.compose.runtime.staticCompositionLocalOf"
    const val IsSystemInDarkTheme = "androidx.compose.foundation.isSystemInDarkTheme"
    const val RoundedCornerShape = "androidx.compose.foundation.shape.RoundedCornerShape"
    const val MaterialTheme = "androidx.compose.material3.MaterialTheme"
    const val LightColorScheme = "androidx.compose.material3.lightColorScheme"
    const val DarkColorScheme = "androidx.compose.material3.darkColorScheme"
    const val Typography = "androidx.compose.material3.Typography"
    const val Shapes = "androidx.compose.material3.Shapes"
}

private val Material3ColorSlots: List<String> =
    listOf(
        "primary",
        "onPrimary",
        "primaryContainer",
        "onPrimaryContainer",
        "inversePrimary",
        "secondary",
        "onSecondary",
        "secondaryContainer",
        "onSecondaryContainer",
        "tertiary",
        "onTertiary",
        "tertiaryContainer",
        "onTertiaryContainer",
        "background",
        "onBackground",
        "surface",
        "onSurface",
        "surfaceVariant",
        "onSurfaceVariant",
        "surfaceTint",
        "inverseSurface",
        "inverseOnSurface",
        "error",
        "onError",
        "errorContainer",
        "onErrorContainer",
        "outline",
        "outlineVariant",
        "scrim",
        "surfaceBright",
        "surfaceContainer",
        "surfaceContainerHigh",
        "surfaceContainerHighest",
        "surfaceContainerLow",
        "surfaceContainerLowest",
        "surfaceDim",
        "primaryFixed",
        "primaryFixedDim",
        "onPrimaryFixed",
        "onPrimaryFixedVariant",
        "secondaryFixed",
        "secondaryFixedDim",
        "onSecondaryFixed",
        "onSecondaryFixedVariant",
        "tertiaryFixed",
        "tertiaryFixedDim",
        "onTertiaryFixed",
        "onTertiaryFixedVariant",
    )

private val Material3TypographySlots: List<String> =
    listOf("display", "headline", "title", "body", "label")
        .flatMap { style -> listOf("Large", "Medium", "Small").map { size -> "$style$size" } }
        .let { slots -> slots + slots.map { "${it}Emphasized" } }

private val Material3ShapeSlots: List<String> =
    listOf(
        "extraSmall",
        "small",
        "medium",
        "large",
        "largeIncreased",
        "extraLarge",
        "extraLargeIncreased",
        "extraExtraLarge",
    )

/**
 * The Penpot group whose tokens fill the Material 3 slots by their exact names, as
 * `material.color.surface-container-low`, `material.type.display-large` or
 * `material.shape.extra-small`, before the tokens whose names only look like a slot.
 */
private const val Material3Group: String = "material"

/** A token as a theme sees it: the token Penpot resolves for that theme, and where it goes. */
private data class ThemeToken(
    val token: PenpotToken,
    val kind: Kind,
    val group: String,
    /** Its folders and its name, as `month.april.frame`. */
    val property: String,
) {
    /** The [property] as one name, as `monthAprilFrame`, which the slots of Material 3 compare. */
    val flatName: String = token.name.substringAfter(".").toCamelName().removeSurrounding("`")
}

/**
 * How to read a theme instance or a token value: its [name] alone, or a call if it depends on the
 * themes of [groups], the indexes of their groups, or on the font families.
 */
private abstract class Value(val name: String, scope: Scope) {
    val groups: List<Int> = scope.groups.sorted()
    val fonts: Boolean = scope.fonts
    val isFunction: Boolean = fonts || groups.isNotEmpty()
}

/** The instance of a token class for some themes, with the [arguments] of its constructor. */
private class Instance(name: String, scope: Scope, val arguments: String) : Value(name, scope)

/** The instances of a token class: [relevant] are the indexes of the groups that change it. */
private data class ClassInstances(
    val relevant: List<Int>,
    val instances: Map<List<PenpotTheme>, Instance>,
    /** The class of the instances. */
    val type: String,
    /** The instances of the folders inside it, which its ones read. */
    val inside: List<ClassInstances>,
)

private typealias TokenFolder = PenpotTokenFolder<Kind>

/** A top-level token value, which reads the ones of [references] in its [expression]. */
private class Declaration(
    name: String,
    scope: Scope,
    val visibility: String,
    val kind: Kind,
    val expression: String,
) : Value(name, scope) {
    val references: List<Declaration> = scope.references.toList()
}

/**
 * Where an expression is written: the themes it already knows, by the index of their group, and
 * what it reads, which are the parameters of its function.
 */
private class Scope(val fixed: Map<Int, PenpotTheme> = emptyMap()) {
    val groups: MutableSet<Int> = mutableSetOf()
    var fonts: Boolean = false
    val references: MutableSet<Declaration> = linkedSetOf()

    fun add(other: Scope) {
        groups += other.groups
        fonts = fonts || other.fonts
        references += other.references
    }
}

/** The parameter with the font families of the token values that need them. */
private const val FontsParameter: String = "fonts"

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
    private val tokens: PenpotTokens,
    private val config: PenpotGeneratorConfig,
) {

    private val warnings: MutableList<String> = mutableListOf()
    private val imports: MutableSet<String> = sortedSetOf()

    /** What is wrong in the tokens, by what it is of, as each combination of the themes has it. */
    private val problems: MutableMap<String, String> = linkedMapOf()

    private val name: String = config.name.toPascalName()
    private val fontsClass: String = "${name}FontFamilies"
    private val shadowLayersClass: String = "${name}ShadowLayers"
    private val lineHeightStyle: String = "${name}LineHeightStyle"
    private val lineHeightFunction: String = "${config.name.toCamelName()}LineHeight"

    /** The Kotlin type of a token of this kind, with the theme's name for its own classes. */
    private val Kind.type: String
        get() = if (this == Kind.ShadowLayers) shadowLayersClass else kotlinType

    private val allTokens: List<PenpotToken> = tokens.sets.values.flatten()

    private val themes: PenpotThemes = PenpotThemes(tokens)

    private val themeGroups: List<PenpotThemeGroup> = themes.groups

    private val combinations: List<PenpotThemeCombination> = themes.combinations

    /** The theme group whose active theme can be read, as `SampleTheme.style`. */
    private val activeGroup: PenpotThemeGroup? = config.material3Theme?.let(themes::group)

    /**
     * The kind of [token]: of its type, but a shadow that needs several layers in some theme is a
     * [Kind.ShadowLayers] in all of them, as a Compose `Shadow` is a single one.
     */
    private fun kindOf(token: PenpotToken): Kind? {
        val kind: Kind? = Kind.of(token.type)
        return if (kind == Kind.Shadow && token.name in themes.layeredShadows) Kind.ShadowLayers
        else kind
    }

    private val families: Map<String, String> by lazy {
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
        val groups: Map<String, Map<String, Kind>> = checkGroups(themeTokens)
        if (groups.isEmpty()) problem("The Penpot file has no tokens that Compose can use")
        val folders: List<TokenFolder> = groups.mapNotNull { (group, properties) ->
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
            attempt { read(themeToken.token, themeToken.kind, Scope()) }
        }
        throw PenpotGenerationException(problems.values.distinct())
    }

    /** Keeps a problem of [subject], which each combination of the themes can find again. */
    private fun problem(message: String, subject: String = message) {
        problems.putIfAbsent(subject, message)
    }

    /** What [block] gives, or null, keeping its problem, if it fails. */
    private fun <T : Any> attempt(block: () -> T): T? =
        try {
            block()
        } catch (exception: PenpotGenerationException) {
            exception.messages.forEach { problem(it) }
            null
        }

    private fun code(
        themeTokens: Map<PenpotThemeCombination, List<ThemeToken>>,
        groups: Map<String, Map<String, Kind>>,
        folders: List<TokenFolder>,
    ): PenpotGeneratedCode {
        // Top-level values initialize in file order, so the token values go before the theme
        // instances that read them, and each token value after the ones it references.
        val classInstances: Map<String, ClassInstances> =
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
            if (Imports.LineHeightStyle in imports) appendLineHeightStyle()
            if (Imports.RoundToInt in imports) appendLineHeightFunction()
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
    private fun StringBuilder.appendLineHeightStyle() {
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
    private fun StringBuilder.appendLineHeightFunction() {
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

    // region themes

    private fun themeTokens(combination: PenpotThemeCombination): List<ThemeToken> {
        val resolved: MutableMap<String, PenpotToken> = linkedMapOf()
        for (set in combination.sets) {
            for (token in tokens.sets[set].orEmpty()) {
                val previous: PenpotToken? = resolved[token.name]
                if (previous != null) checkOverride(combination, previous, token)
                resolved[token.name] = token
            }
        }
        return resolved.values.mapNotNull { token ->
            val kind: Kind = kindOrWarn(token) ?: return@mapNotNull null
            val path: List<String> = token.name.split(".")
            if (path.size < 2) {
                problem(
                    "The Penpot token `${token.name}` of `${token.set}` has no group: name it " +
                        "with a group first, as `color.${token.name}`"
                )
                return@mapNotNull null
            }
            val numbered: String? = path.firstOrNull { it.first().isDigit() }
            if (numbered != null) {
                problem(
                    "The Penpot token `${token.name}` of `${token.set}` has a name that starts " +
                        "with a number, `$numbered`: rename it in Penpot, as `space.md` " +
                        "instead of `space.4`"
                )
                return@mapNotNull null
            }
            ThemeToken(
                token = token,
                kind = kind,
                group = path.first(),
                property = PenpotTokenFolder.path(path.drop(1).joinToString(".")),
            )
        }
    }

    /**
     * Penpot resolves a token that several active sets have by set order, whatever their types, but
     * a Compose property has a single type.
     */
    private fun checkOverride(
        combination: PenpotThemeCombination,
        previous: PenpotToken,
        token: PenpotToken,
    ) {
        if (previous.type == token.type) return
        fun themesOf(set: String): String =
            combination.themes.filter { set in it.sets }.joinToString(" and ") { "`${it.name}`" }
        problem(
            subject = "type of ${token.name}",
            message =
                "The Penpot token `${token.name}` is a `${previous.type}` in `${previous.set}` " +
                    "(theme ${themesOf(previous.set)}) and a `${token.type}` in `${token.set}` " +
                    "(theme ${themesOf(token.set)}), which are selected together " +
                    "(${combination.label}): give both the same type, or different names",
        )
    }

    private val warnedTypes: MutableSet<String> = mutableSetOf()

    private fun kindOrWarn(token: PenpotToken): Kind? {
        val kind: Kind? = kindOf(token)
        if (kind == null && warnedTypes.add("${token.type}:${token.name}")) {
            warnings +=
                "The Penpot token `${token.name}` is skipped: Compose has no type for " +
                    "`${token.type}` tokens"
        }
        return kind
    }

    /** The properties of each group, which every theme must have, with the same kind. */
    private fun checkGroups(
        themeTokens: Map<PenpotThemeCombination, List<ThemeToken>>
    ): Map<String, Map<String, Kind>> {
        val groups: MutableMap<String, MutableMap<String, Kind>> = sortedMapOf()
        themeTokens.forEach { (combination, list) ->
            list
                .groupBy { it.group to it.property }
                .filterValues { it.size > 1 }
                .forEach { (key, clashing) ->
                    problem(
                        subject = "name of ${key.first}.${key.second}",
                        message =
                            "The Penpot tokens ${clashing.joinToString { "`${it.token.name}`" }} " +
                                "of the themes ${combination.label} have the same Kotlin name " +
                                "`${key.first}.${key.second}`",
                    )
                }
            list.forEach { themeToken ->
                val properties = groups.getOrPut(themeToken.group) { sortedMapOf() }
                val previous: Kind? = properties.put(themeToken.property, themeToken.kind)
                if (previous != null && previous != themeToken.kind) {
                    problem(
                        subject = "type of ${themeToken.token.name}",
                        message =
                            "The Penpot token `${themeToken.token.name}` is a `${previous.type}`" +
                                " in some themes and a `${themeToken.kind.type}` in " +
                                combination.label,
                    )
                }
            }
        }
        themeTokens.forEach { (combination, list) ->
            val present: Set<Pair<String, String>> = list.map { it.group to it.property }.toSet()
            val missing: List<String> = groups.flatMap { (group, properties) ->
                properties.keys.filter { (group to it) !in present }.map { "$group.$it" }
            }
            if (missing.isNotEmpty()) {
                problem(
                    subject = "missing ${missing.joinToString()}",
                    message =
                        "The Penpot themes ${combination.label} have no tokens for " +
                            "${missing.joinToString()}, which other themes have",
                )
            }
        }
        return groups
    }

    /** The generated names that must not clash, at the top level and in the composable. */
    private fun checkNames(
        groups: Map<String, Map<String, Kind>>,
        folders: List<TokenFolder>,
    ) {
        val drawings: List<Pair<String, String>> =
            listOfNotNull(
                ("icon" to "the icons").takeIf { config.hasIcons },
                ("image" to "the images").takeIf { config.hasImages },
            )
        val topLevel: List<Pair<String, String>> =
            drawings.map { (property, what) -> "$name${property.toPascalName()}s" to what } +
                listOf("${name}Theme" to "the theme", fontsClass to "the font families class") +
                listOfNotNull(
                    (shadowLayersClass to "the shadow layers class").takeIf {
                        groups.values.any { Kind.ShadowLayers in it.values }
                    }
                ) +
                folders
                    .flatMap { it.all() }
                    .distinctBy { it.className to it.sharedName() }
                    .map { it.className to "the `${it.sharedName()}` token class" } +
                themeGroups.map { enumName(it) to "the `${it.name}` theme enum" }
        val composable: List<Pair<String, String>> =
            listOf("content" to "the content", "fontFamilies" to "the font families") +
                families.map { (family, parameter) -> parameter to "the `$family` font family" } +
                themeGroups.map { parameter(it) to "the `${it.name}` theme group" } +
                groups.keys.map { groupProperty(it).removeSurrounding("`") to "the `$it` tokens" }
        val theme: List<Pair<String, String>> =
            listOfNotNull(activeGroup?.let { parameter(it) to "the `${it.name}` theme group" }) +
                drawings +
                groups.keys.map { groupProperty(it).removeSurrounding("`") to "the `$it` tokens" }
        listOf(topLevel, composable, theme).forEach { names ->
            names
                .groupBy({ it.first }, { it.second })
                .filterValues { it.size > 1 }
                .forEach { (kotlinName, owners) ->
                    problem(
                        "${owners.joinToString(" and ").replaceFirstChar(Char::uppercaseChar)} " +
                            "have the same Kotlin name `$kotlinName`: rename one in Penpot"
                    )
                }
        }
    }

    /**
     * Each token class has one instance per combination of the theme groups that change it, so a
     * class that only the `Mode` group changes has a `Light` and a `Dark` instance, whatever the
     * other groups are.
     */
    private fun classInstances(
        folder: TokenFolder,
        tokens: Map<PenpotThemeCombination, List<ThemeToken>>,
    ): ClassInstances {
        fun List<ThemeToken>.inFolder(name: String): List<ThemeToken> = filter {
            it.property.startsWith("$name.")
        }
            .map { it.copy(property = it.property.removePrefix("$name.")) }
        // Each folder has its own instances, so only what a theme changes is in several ones
        val inside: Map<String, ClassInstances> =
            folder.folders.mapValues { (name, child) ->
                classInstances(child, tokens.mapValues { (_, list) -> list.inFolder(name) })
            }
        fun arguments(combination: PenpotThemeCombination, scope: Scope): String = buildString {
            tokens
                .getValue(combination)
                .filter { it.property in folder.tokens }
                .sortedBy { it.property }
                .forEach { appendLine("    ${it.property} = ${read(it.token, it.kind, scope)},") }
            inside.forEach { (name, child) ->
                val selected: List<PenpotTheme> = child.relevant.map { combination.themes[it] }
                val instance: Instance = child.instances.getValue(selected)
                appendLine("    $name = ${read(instance, scope)},")
            }
        }
        val relevant: List<Int> =
            themes.relevantGroups(combinations.associateWith { arguments(it, Scope()) })
        val instances: Map<List<PenpotTheme>, Instance> =
            combinations
                .groupBy { combination -> relevant.map { combination.themes[it] } }
                .mapValues { (selected, list) ->
                    val scope = Scope(fixed = relevant.zip(selected).toMap())
                    val arguments: String = arguments(list.first(), scope)
                    Instance(instanceName(selected, folder), scope, arguments)
                }
        return ClassInstances(
            relevant = relevant,
            instances = instances,
            type = folder.className,
            inside = inside.values.toList(),
        )
    }

    /** The constructor of [folder] can't have more parameters than the JVM allows. */
    private fun checkSlots(folder: TokenFolder) {
        val slots: Int = OwnSlots + folder.tokens.values.sumOf { it.slots } + folder.folders.size
        if (slots <= MaxSlots) return
        problem(
            "The Penpot folder `${folder.name}` has ${folder.tokens.size} tokens, which are too " +
                "many for a class: they take $slots slots of its constructor, and the JVM has " +
                "$MaxSlots. Group some of them in folders in Penpot, as " +
                "`${folder.name}.map.${folder.tokens.keys.first()}`"
        )
    }

    /** The folder, or for one that shares its class, the pattern of all of them. */
    private fun TokenFolder.sharedName(): String =
        if (isShared) "${path.dropLast(1).joinToString(".")}.*" else name

    // endregion

    // region emission

    private fun groupClass(group: String): String = "$name${group.toPascalName()}"

    private fun groupProperty(group: String): String = group.toCamelName()

    private fun local(group: String): String = "Local${groupClass(group)}"

    private fun enumName(group: PenpotThemeGroup): String = group.enumName(name)

    private fun parameter(group: PenpotThemeGroup): String = group.parameter

    private fun themeEntry(theme: PenpotTheme): String = theme.entryName

    private fun instanceName(selected: List<PenpotTheme>, folder: TokenFolder): String =
        selected.joinToString("") { themeEntry(it) }.ifEmpty { "Default" } +
            name +
            folder.path.joinToString("") {
                it.removeSurrounding("`").replaceFirstChar(Char::uppercaseChar)
            }

    /** The name of [value]: a function's starts in lowercase. */
    private fun kotlinName(value: Value): String =
        if (value.isFunction) value.name.replaceFirstChar(Char::lowercaseChar) else value.name

    /** The start of [value], as `val Name: Type =` or `fun name(mode: SampleMode): Type =`. */
    private fun signature(value: Value, visibility: String, type: String): String {
        if (!value.isFunction) return "$visibility val ${value.name}: $type ="
        val groups: List<PenpotThemeGroup> = value.groups.map { themeGroups[it] }
        val clashing: PenpotThemeGroup? = groups.firstOrNull { parameter(it) == FontsParameter }
        if (value.fonts && clashing != null) {
            fail(
                "The `${clashing.name}` theme group has the Kotlin name `$FontsParameter`, which " +
                    "the generated code uses for the font families: rename it in Penpot"
            )
        }
        val parameters: List<String> =
            groups.map { "${parameter(it)}: ${enumName(it)}" } +
                listOfNotNull("$FontsParameter: $fontsClass".takeIf { value.fonts })
        return "$visibility fun ${kotlinName(value)}(${parameters.joinToString()}): $type ="
    }

    private fun StringBuilder.appendThemeObject(groups: Map<String, Map<String, Kind>>) {
        imports += listOf(Imports.Composable, Imports.ReadOnlyComposable)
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

    private fun StringBuilder.appendThemeEnums() {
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

    private fun PenpotThemeGroup.isLightDark(): Boolean =
        themes.map { it.name.lowercase() }.toSet() == setOf("light", "dark")

    private fun defaultOf(group: PenpotThemeGroup): String {
        val enum: String = enumName(group)
        return if (group.isLightDark()) {
            imports += Imports.IsSystemInDarkTheme
            val dark: String = themeEntry(group.themes.first { it.name.equals("dark", true) })
            val light: String = themeEntry(group.themes.first { it.name.equals("light", true) })
            "if (isSystemInDarkTheme()) $enum.$dark else $enum.$light"
        } else {
            "$enum.${themeEntry(group.themes.first())}"
        }
    }

    /** A `when` on the [relevant] theme groups, nested, with [leaf] for each selection. */
    private fun selection(
        relevant: List<Int>,
        indent: String,
        selected: List<PenpotTheme> = emptyList(),
        leaf: (List<PenpotTheme>) -> String,
    ): String {
        val index: Int = relevant.firstOrNull() ?: return leaf(selected)
        val group: PenpotThemeGroup = themeGroups[index]
        return buildString {
            appendLine("when (${parameter(group)}) {")
            group.themes.forEach { theme ->
                val branch: String =
                    selection(relevant.drop(1), "$indent    ", selected + theme, leaf)
                appendLine("$indent    ${enumName(group)}.${themeEntry(theme)} -> $branch")
            }
            append("$indent}")
        }
    }

    private fun StringBuilder.appendTheme(
        themeTokens: Map<PenpotThemeCombination, List<ThemeToken>>,
        classInstances: Map<String, ClassInstances>,
    ) {
        imports += listOf(Imports.Composable, Imports.CompositionLocalProvider)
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
            imports += Imports.FontFamily
            appendLine("    $parameter: FontFamily,")
        }
        themeGroups.forEach { group ->
            appendLine("    ${parameter(group)}: ${enumName(group)} = ${defaultOf(group)},")
        }
        appendLine("    content: @Composable () -> Unit,")
        appendLine(") {")
        if (families.isNotEmpty()) {
            imports += Imports.Remember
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
                    val instance: Instance = instances.instances.getValue(selected)
                    val arguments: List<String> =
                        instance.groups.map { parameter(themeGroups[it]) } +
                            listOfNotNull("fontFamilies".takeIf { instance.fonts })
                    if (instance.isFunction) "${kotlinName(instance)}(${arguments.joinToString()})"
                    else instance.name
                }
            val all: Collection<Instance> = instances.instances.values
            if (all.any { it.isFunction }) {
                imports += Imports.Remember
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
    private fun StringBuilder.appendTextSelection(
        groups: Set<String>,
        themeTokens: Map<PenpotThemeCombination, List<ThemeToken>>,
    ): String {
        val colors: Set<String> =
            themeTokens
                .getValue(combinations.first())
                .filter { it.group == ColorGroup && it.kind == Kind.Color }
                .map { it.property }
                .toSet()
        if (ColorGroup !in groups || SelectionColor !in colors) return "content()"
        imports += listOf(Imports.Remember, Imports.LocalTextSelection, Imports.TextSelection)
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

    private fun StringBuilder.appendGroupClasses(folders: List<TokenFolder>) {
        imports += Imports.Immutable
        val all: List<TokenFolder> = folders.flatMap { it.all() }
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
        if (all.any { Kind.ShadowLayers in it.tokens.values }) appendShadowLayersClass()
    }

    private fun StringBuilder.appendShadowLayersClass() {
        imports += listOf(Imports.Immutable, Imports.Shadow)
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

    private fun StringBuilder.appendInstances(classInstances: Map<String, ClassInstances>) {
        fun append(instances: ClassInstances) {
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

    private fun StringBuilder.appendLocals(groups: Map<String, Map<String, Kind>>) {
        imports += listOf(Imports.ProvidableCompositionLocal, Imports.StaticCompositionLocalOf)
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

    private fun StringBuilder.appendFontsClass() {
        imports += Imports.FontFamily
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
    private fun StringBuilder.appendBases() {
        val appended: MutableSet<Declaration> = mutableSetOf()
        fun appendInOrder(declaration: Declaration) {
            if (!appended.add(declaration)) return
            declaration.references.forEach(::appendInOrder)
            val type: String = declaration.kind.type
            appendLine(signature(declaration, declaration.visibility, type))
            appendLine("    ${declaration.expression}")
            appendLine()
        }
        allTokens.mapNotNull { declarations[it] }.forEach(::appendInOrder)
    }

    // endregion

    // region values

    private fun baseName(token: PenpotToken): String =
        token.set.toPascalName() + token.name.toPascalName()

    private val declarations: MutableMap<PenpotToken, Declaration> = mutableMapOf()

    /** The value of [token], a function if it depends on the themes or on the fonts. */
    private fun declaration(token: PenpotToken, kind: Kind): Declaration =
        declarations.getOrPut(token) {
            resolving(token) {
                importsFor(kind)
                val scope = Scope(fixed = themes.fixedThemes(token))
                val expression: String = expression(token, kind, token.value, token.name, scope)
                Declaration(baseName(token), scope, config.tokenVisibility, kind, expression)
            }
        }

    private val resolving: MutableList<PenpotToken> = mutableListOf()

    /** Runs [block], which follows the references of [token], unless they come back to it. */
    private fun <T> resolving(token: PenpotToken, block: () -> T): T {
        if (token in resolving) {
            val cycle: List<PenpotToken> = resolving.dropWhile { it != token } + token
            fail(
                "The Penpot tokens ${cycle.joinToString(" -> ") { "`${it.name}`" }} reference " +
                    "each other, so they have no value"
            )
        }
        resolving += token
        return block().also { resolving.removeAt(resolving.lastIndex) }
    }

    /** Reads [value] from [scope], which needs the same themes and fonts. */
    private fun read(value: Value, scope: Scope): String {
        if (value is Declaration) scope.references += value
        if (!value.isFunction) return value.name
        val arguments: List<String> =
            value.groups.map { index ->
                val group: PenpotThemeGroup = themeGroups[index]
                val theme: PenpotTheme? = scope.fixed[index]
                if (theme != null) {
                    "${enumName(group)}.${themeEntry(theme)}"
                } else {
                    scope.groups += index
                    parameter(group)
                }
            }
        if (value.fonts) scope.fonts = true
        val all: List<String> = arguments + listOfNotNull(FontsParameter.takeIf { value.fonts })
        return "${kotlinName(value)}(${all.joinToString()})"
    }

    /** How a theme instance or another token reads [token], as a [kind]. */
    private fun read(token: PenpotToken, kind: Kind, scope: Scope): String =
        when {
            kind == Kind.FontFamily -> family(token, scope)
            kind == Kind.ShadowLayers && kindOf(token) == Kind.Shadow -> layers(token, scope)
            else -> read(declaration(token, kind), scope)
        }

    /**
     * The value of [reference], which [what] of [from] has: the token itself, or the function that
     * selects it by theme.
     */
    private fun reference(
        from: PenpotToken,
        kind: Kind,
        reference: PenpotReference,
        what: String,
        scope: Scope,
    ): String {
        reference.tokens.values.forEach { referenced ->
            val referencedKind: Kind? = kindOf(referenced)
            val isLayer: Boolean = kind == Kind.ShadowLayers && referencedKind == Kind.Shadow
            if (referencedKind != kind && !isLayer) {
                fail(
                    "`$what` of the Penpot token `${from.name}` references " +
                        "`${referenced.name}`, a `${referenced.type}` token"
                )
            }
        }
        if (reference.relevant.isEmpty()) return read(reference.tokens.values.single(), kind, scope)
        val selector: Declaration =
            selectors.getOrPut(reference to kind) { selector(from, kind, reference) }
        return read(selector, scope)
    }

    private val selectors: MutableMap<Pair<PenpotReference, Kind>, Declaration> = mutableMapOf()

    /**
     * The function that selects the token of a reference that is a different one in each theme, as
     * `colorGlassOf(mode)` for `{color.glass}`.
     */
    private fun selector(from: PenpotToken, kind: Kind, reference: PenpotReference): Declaration {
        importsFor(kind)
        val scope = Scope()
        val expression: String =
            selection(reference.relevant, indent = "    ") { selected ->
                val token: PenpotToken? = reference.tokens[selected]
                if (token != null) {
                    val branch = Scope(fixed = reference.relevant.zip(selected).toMap())
                    read(token, kind, branch).also { scope.add(branch) }
                } else {
                    "error(\"No token of this theme reads `${reference.name}`\")"
                }
            }
        scope.groups += reference.relevant
        val isLayers: Boolean =
            kind == Kind.ShadowLayers && reference.name !in themes.layeredShadows
        val base: String = reference.name.toPascalName() + if (isLayers) "LayersOf" else "Of"
        // The same reference can be other tokens for the ones of another set.
        val ofSet: String = base + from.set.toPascalName()
        val names: Sequence<String> =
            sequenceOf(base, ofSet) + generateSequence(2) { it + 1 }.map { "$ofSet$it" }
        val used: Set<String> = selectors.values.map { it.name }.toSet()
        return Declaration(names.first { it !in used }, scope, "private", kind, expression)
    }

    private fun family(token: PenpotToken, scope: Scope): String =
        resolving(token) { family(token, token.value, token.name, scope) }

    private fun family(
        token: PenpotToken,
        value: JsonElement,
        what: String,
        scope: Scope,
    ): String {
        // Penpot saves a font family as a list, even if it is a reference.
        val single: JsonElement = (value as? JsonArray)?.singleOrNull() ?: value
        val reference: PenpotReference? = themes.referenceOrNull(token, single)
        if (reference != null) return reference(token, Kind.FontFamily, reference, what, scope)
        val family: String =
            familyNameOrNull(value)
                ?: fail("The Penpot ${token.type} token `${token.name}` has no font family")
        scope.fonts = true
        return "$FontsParameter.${families.getValue(family)}"
    }

    /** [token], a shadow of a single layer, for one that needs several in some theme. */
    private fun layers(token: PenpotToken, scope: Scope): String {
        val reference: PenpotReference? = themes.referenceOrNull(token, token.value)
        if (reference != null) {
            return resolving(token) {
                reference(token, Kind.ShadowLayers, reference, token.name, scope)
            }
        }
        val value: JsonElement = token.value
        val layer: JsonElement? = if (value is JsonArray) value.singleOrNull() else value
        val shadow = "listOf(${read(declaration(token, Kind.Shadow), scope)})"
        return if ((layer as? JsonObject)?.isInset == true) {
            "$shadowLayersClass(drop = emptyList(), inner = $shadow)"
        } else {
            "$shadowLayersClass(drop = $shadow, inner = emptyList())"
        }
    }

    private fun familyNameOrNull(value: JsonElement): String? =
        when (value) {
                is JsonArray -> (value.firstOrNull() as? JsonPrimitive)?.contentOrNull
                is JsonPrimitive -> value.contentOrNull
                else -> null
            }
            ?.takeUnless { "{" in it }
            ?.split(",")
            ?.first()
            ?.trim()
            ?.removeSurrounding("\"")
            ?.removeSurrounding("'")

    private fun expression(
        token: PenpotToken,
        kind: Kind,
        value: JsonElement,
        what: String,
        scope: Scope,
    ): String {
        val reference: PenpotReference? = themes.referenceOrNull(token, value)
        if (reference != null) return reference(token, kind, reference, what, scope)
        return when (kind) {
            Kind.Color -> color(value.text(what))
            Kind.Dp -> "${number(value.text(what), what, units = setOf("px"))}.dp"
            Kind.Sp -> "${number(value.text(what), what, units = setOf("px"))}.sp"
            Kind.FontWeight -> "FontWeight(${fontWeight(value.text(what), what)})"
            Kind.FontFamily -> family(token, value, what, scope)
            Kind.TextUnit -> textUnit(value.text(what), what)
            Kind.Float -> float(value.text(what), what)
            Kind.TextStyle -> textStyle(token, value, scope)
            Kind.Shadow -> shadow(token, value, scope)
            Kind.ShadowLayers -> shadowLayers(token, value, scope)
            Kind.TextDecoration -> textDecoration(value.text(what), what)
        }
    }

    private fun JsonElement.text(what: String): String =
        (this as? JsonPrimitive)?.contentOrNull?.trim()
            ?: fail("The value of `$what` is not a single value: $this")

    private fun color(text: String): String {
        imports += Imports.Color
        val argb: Long =
            parseColorOrNull(text)
                ?: fail("`$text` is not a color the Penpot Gradle plugin can read")
        return "Color(0x${argb.toString(16).uppercase().padStart(8, '0')})"
    }

    private fun number(text: String, what: String, units: Set<String> = emptySet()): String {
        val unit: String? = units.firstOrNull { text.endsWith(it) }
        val raw: String = if (unit != null) text.removeSuffix(unit).trim() else text
        val number: Double = raw.toDoubleOrNull() ?: fail("`$text` of `$what` is not a number")
        return number.literal()
    }

    private fun Double.literal(): String =
        if (this % 1.0 == 0.0 && kotlin.math.abs(this) < Int.MAX_VALUE) "${toInt()}"
        else toBigDecimal().stripTrailingZeros().toPlainString()

    private fun float(text: String, what: String): String {
        val value: Double =
            if (text.endsWith("%")) (number(text.removeSuffix("%"), what).toDouble() / 100)
            else number(text, what).toDouble()
        return "${value.toBigDecimal().stripTrailingZeros().toPlainString()}f"
    }

    private fun fontWeight(text: String, what: String): String =
        text.toIntOrNull()?.toString()
            ?: when (text.lowercase().replace("-", "").replace(" ", "")) {
                "thin",
                "hairline" -> "100"
                "extralight",
                "ultralight" -> "200"
                "light" -> "300"
                "regular",
                "normal" -> "400"
                "medium" -> "500"
                "semibold",
                "demibold" -> "600"
                "bold" -> "700"
                "extrabold",
                "ultrabold" -> "800"
                "black",
                "heavy" -> "900"
                else -> fail("`$text` of `$what` is not a font weight")
            }

    /** A unitless number or a percentage is relative to the font size, pixels are `sp`. */
    private fun textUnit(text: String, what: String): String =
        when {
            text.endsWith("%") -> {
                imports += Imports.Em
                val value: Double = number(text.removeSuffix("%"), what).toDouble() / 100
                "${value.toBigDecimal().stripTrailingZeros().toPlainString()}.em"
            }
            text.endsWith("px") -> {
                imports += Imports.Sp
                "${number(text, what, units = setOf("px"))}.sp"
            }
            text.toDoubleOrNull() == 0.0 -> {
                imports += Imports.Sp
                "0.sp"
            }
            else -> {
                imports += Imports.Em
                "${number(text, what)}.em"
            }
        }

    private fun textDecoration(text: String, what: String): String {
        imports += Imports.TextDecoration
        return when (text.lowercase()) {
            "underline" -> "TextDecoration.Underline"
            "line-through",
            "strike-through",
            "strikethrough" -> "TextDecoration.LineThrough"
            "none" -> "TextDecoration.None"
            else -> fail("`$text` of `$what` is not a text decoration")
        }
    }

    private fun textStyle(token: PenpotToken, value: JsonElement, scope: Scope): String {
        imports += Imports.TextStyle
        val fields: JsonObject =
            value as? JsonObject
                ?: fail("The Penpot typography `${token.name}` is not a composite value: $value")
        val arguments: MutableList<String> = mutableListOf()
        fields["fontFamilies"]?.let { value ->
            val what = "fontFamilies of ${token.name}"
            arguments += "fontFamily = ${family(token, value, what, scope)}"
        }
        fun field(key: String, argument: String, kind: Kind) {
            val field: JsonElement = fields[key] ?: return
            importsFor(kind)
            val what = "$key of ${token.name}"
            arguments += "$argument = ${expression(token, kind, field, what, scope)}"
        }
        field("fontSizes", "fontSize", Kind.Sp)
        field("fontWeights", "fontWeight", Kind.FontWeight)
        fields["lineHeights"]?.let { value ->
            importsFor(Kind.TextUnit)
            arguments += "lineHeight = ${lineHeight(token, fields, value, scope)}"
            imports += Imports.LineHeightStyle
            arguments += "lineHeightStyle = $lineHeightStyle"
        }
        field("letterSpacing", "letterSpacing", Kind.TextUnit)
        field("textDecoration", "textDecoration", Kind.TextDecoration)
        val known: Set<String> =
            setOf(
                "fontFamilies",
                "fontSizes",
                "fontWeights",
                "lineHeights",
                "letterSpacing",
                "textDecoration",
            )
        fields.keys
            .filterNot { it in known }
            .forEach { key ->
                warnings += "`$key` of the Penpot typography `${token.name}` is skipped"
            }
        return "TextStyle(${arguments.joinToString()})"
    }

    /**
     * The line height of a typography, as Penpot lays out each line: in whole pixels, its font size
     * by its line height rounded, as 14 for 12 × 1.2 = 14.4. Compose would keep 14.4 and round up
     * the height of the whole text, to 15. It stays relative to the font size, as `(14f / 12f).em`,
     * so a style copied with another font size keeps its proportion. A line height in pixels, or
     * without a font size, is kept; one that references other tokens is rounded by
     * [lineHeightFunction] in the theme.
     */
    private fun lineHeight(
        token: PenpotToken,
        fields: JsonObject,
        value: JsonElement,
        scope: Scope,
    ): String {
        val what = "lineHeights of ${token.name}"
        fun kept(): String = expression(token, Kind.TextUnit, value, what, scope)
        val fontSizeValue: JsonElement = fields["fontSizes"] ?: return kept()
        val isLiteral: Boolean =
            themes.referenceOrNull(token, value) == null &&
                themes.referenceOrNull(token, fontSizeValue) == null
        if (!isLiteral) {
            val fontSize: String =
                expression(token, Kind.Sp, fontSizeValue, "fontSizes of ${token.name}", scope)
            imports += listOf(Imports.Em, Imports.TextUnit, Imports.RoundToInt)
            return "$lineHeightFunction($fontSize, ${kept()})"
        }
        val multiplier: BigDecimal = relativeLineHeight(value.text(what)) ?: return kept()
        val fontSize = BigDecimal(number(fontSizeValue.text(what), what, units = setOf("px")))
        val pixels: BigDecimal = (fontSize * multiplier).setScale(0, RoundingMode.HALF_UP)
        // Penpot's own line height when it is already whole pixels, as 1.2 for a font of 20
        if ((fontSize * multiplier).compareTo(pixels) == 0) return kept()
        imports += Imports.Em
        return "(${pixels.toPlainString()}f / ${fontSize.stripTrailingZeros().toPlainString()}f).em"
    }

    /** A line height relative to the font size, as `1.2` or `120%`, as a multiplier; else null. */
    private fun relativeLineHeight(text: String): BigDecimal? =
        when {
            text.endsWith("%") ->
                text.removeSuffix("%").trim().toBigDecimalOrNull()?.movePointLeft(2)
            else -> text.toBigDecimalOrNull()?.takeIf { it.signum() != 0 }
        }

    private fun shadow(token: PenpotToken, value: JsonElement, scope: Scope): String {
        val layers: List<JsonElement> = if (value is JsonArray) value.toList() else listOf(value)
        val layer: JsonObject =
            layers.singleOrNull() as? JsonObject
                ?: fail("The Penpot shadow `${token.name}` has ${layers.size} layers")
        if (layer.isInset) {
            warnings +=
                "The Penpot shadow `${token.name}` is inset: draw it with `Modifier.innerShadow`"
        }
        return shadowLayer(token, layer, scope)
    }

    /**
     * A shadow of several layers, as `SampleShadowLayers(drop = listOf(…), inner = listOf(…))`, its
     * drop and inner layers in Penpot's order.
     */
    private fun shadowLayers(token: PenpotToken, value: JsonElement, scope: Scope): String {
        val layers: List<JsonObject> =
            (value as? JsonArray ?: listOf(value)).map {
                it as? JsonObject ?: fail("A layer of the Penpot shadow `${token.name}` is not one")
            }
        val (inner: List<JsonObject>, drop: List<JsonObject>) = layers.partition { it.isInset }
        fun list(layers: List<JsonObject>): String =
            if (layers.isEmpty()) "emptyList()"
            else
                layers.joinToString(prefix = "listOf(", postfix = ")") {
                    shadowLayer(token, it, scope)
                }
        return "$shadowLayersClass(drop = ${list(drop)}, inner = ${list(inner)})"
    }

    private val JsonObject.isInset: Boolean
        get() = (this["inset"] as? JsonPrimitive)?.booleanOrNull == true

    private fun shadowLayer(token: PenpotToken, layer: JsonObject, scope: Scope): String {
        imports += listOf(Imports.Shadow, Imports.DpOffset, Imports.Dp, Imports.DpExt)
        fun dp(key: String): String {
            val field: JsonElement = layer[key] ?: return "0.dp"
            return expression(token, Kind.Dp, field, "$key of ${token.name}", scope)
        }
        val colorField: JsonElement =
            layer["color"] ?: fail("The Penpot shadow `${token.name}` has no color")
        val color: String =
            expression(token, Kind.Color, colorField, "color of ${token.name}", scope)
        return "Shadow(radius = ${dp("blur")}, color = $color, spread = ${dp("spread")}, " +
            "offset = DpOffset(x = ${dp("offsetX")}, y = ${dp("offsetY")}))"
    }

    private fun importsFor(kind: Kind) {
        imports +=
            when (kind) {
                Kind.Color -> listOf(Imports.Color)
                Kind.Dp -> listOf(Imports.Dp, Imports.DpExt)
                Kind.Sp -> listOf(Imports.TextUnit, Imports.Sp)
                Kind.FontWeight -> listOf(Imports.FontWeight)
                Kind.FontFamily -> listOf(Imports.FontFamily)
                Kind.TextUnit -> listOf(Imports.TextUnit)
                Kind.Float -> emptyList()
                Kind.TextStyle -> listOf(Imports.TextStyle)
                Kind.Shadow -> listOf(Imports.Shadow)
                Kind.ShadowLayers -> listOf(Imports.Shadow)
                Kind.TextDecoration -> listOf(Imports.TextDecoration)
            }
    }

    // endregion

    // region material 3

    private data class Slot(val group: String, val property: String)

    private fun StringBuilder.appendMaterial3(
        material3: PenpotMaterial3Config,
        themeTokens: Map<PenpotThemeCombination, List<ThemeToken>>,
        content: String,
    ) {
        imports += Imports.MaterialTheme
        val reference: List<ThemeToken> = themeTokens.getValue(combinations.first())
        val colors: Map<String, Slot> =
            slots("color", "color", Material3ColorSlots, material3.colors, reference) {
                it.kind == Kind.Color
            }
        val typography: Map<String, Slot> =
            slots("typography", "type", Material3TypographySlots, material3.typography, reference) {
                it.kind == Kind.TextStyle
            }
        val shapes: Map<String, Slot> =
            slots("shape", "shape", Material3ShapeSlots, material3.shapes, reference) {
                it.kind == Kind.Dp && it.token.type == "borderRadius"
            }
        fun Slot.read(): String = "${group.toCamelName().removeSurrounding("`")}.$property"
        fun Map<String, Slot>.keys(): String =
            values.map { it.group.toCamelName().removeSurrounding("`") }.distinct().joinToString()

        // The token groups can be `typography` or `shapes` too, so these names are prefixed.
        val arguments: MutableList<String> = mutableListOf()
        if (colors.isNotEmpty()) {
            imports += listOf(Imports.LightColorScheme, Imports.Remember)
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
                imports += Imports.DarkColorScheme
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
            imports += listOf(Imports.Typography, Imports.Remember)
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
            imports += listOf(Imports.Shapes, Imports.RoundedCornerShape, Imports.Remember)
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
     * Material slot → the token that fills it: the exceptions first, then the `material` tokens
     * named as the slot (`material.<prefix>.<slot>`), then the other tokens by name.
     */
    private fun slots(
        category: String,
        prefix: String,
        slots: List<String>,
        exceptions: Map<String, String>,
        reference: List<ThemeToken>,
        accepts: (ThemeToken) -> Boolean,
    ): Map<String, Slot> {
        val candidates: List<ThemeToken> = reference.filter(accepts)
        val result: MutableMap<String, Slot> = linkedMapOf()
        exceptions.forEach { (tokenName, slot) ->
            if (slot !in slots) {
                problem(
                    "`$slot` is not a Material 3 $category slot; the slots are ${slots.joinToString()}"
                )
            }
            val token: ThemeToken? = candidates.firstOrNull { it.token.name == tokenName }
            if (token == null) {
                problem("The Penpot token `$tokenName` doesn't exist or is not a $category token")
            } else {
                result[slot] = Slot(token.group, token.property)
            }
        }
        val excepted: Set<String> = exceptions.keys
        slots
            .filterNot { it in result }
            .forEach { slot ->
                val exact: ThemeToken? = candidates.firstOrNull {
                    it.token.name !in excepted &&
                        it.group == Material3Group &&
                        it.flatName == "$prefix${slot.replaceFirstChar(Char::uppercaseChar)}"
                }
                if (exact != null) result[slot] = Slot(exact.group, exact.property)
            }
        slots
            .filterNot { it in result }
            .forEach { slot ->
                val matches: List<ThemeToken> = candidates.filter {
                    it.token.name !in excepted &&
                        it.group != Material3Group &&
                        it.flatName.expandSizes() == slot
                }
                when {
                    matches.size == 1 -> result[slot] = Slot(matches[0].group, matches[0].property)
                    matches.size > 1 ->
                        problem(
                            "The Penpot tokens ${matches.joinToString { "`${it.token.name}`" }} " +
                                "match the Material 3 $category `$slot`: choose one with an exception"
                        )
                }
            }
        val unmapped: List<String> = slots.filterNot { it in result }
        if (unmapped.isNotEmpty()) {
            warnings +=
                "No Penpot token for the Material 3 $category slots ${unmapped.joinToString()}, " +
                    "which keep Material's defaults"
        }
        return slots.filter { it in result }.associateWith { result.getValue(it) }
    }

    // endregion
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
