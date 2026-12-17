package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A Penpot theme group, as `Mode` with `Light` and `Dark`: one parameter of the composable. */
internal data class PenpotThemeGroup(val name: String, val themes: List<PenpotTheme>) {

    /** The parameter of the theme composable, as `mode`. */
    val parameter: String =
        if (name.isEmpty()) "variant" else name.toCamelName().removeSurrounding("`")

    /** The enum of its themes in the theme [themeName], as `SampleMode` for `Sample`. */
    fun enumName(themeName: String): String =
        if (name.isEmpty()) "${themeName}ThemeVariant" else "$themeName${name.toPascalName()}"
}

/** The enum entry of a theme, as `Light`. */
internal val PenpotTheme.entryName: String
    get() = name.toPascalName()

/**
 * One theme selected in each group, with the sets they enable in Penpot's set order, which is how
 * Penpot resolves a token that several sets have: the last set wins.
 */
internal data class PenpotThemeCombination(
    val themes: List<PenpotTheme>,
    val sets: List<String>,
    val sourceSets: List<String>,
) {
    val label: String = themes.joinToString(" + ") { "`${it.name}`" }
}

/**
 * The token that a reference, as `{color.glass}`, reads. It can be a different one in each theme:
 * [tokens] has one per selection of the theme groups of [relevant], the indexes of the groups that
 * change it, which are none if it is always the same token.
 */
internal data class PenpotReference(
    val name: String,
    val relevant: List<Int>,
    val tokens: Map<List<PenpotTheme>, PenpotToken>,
)

private val ReferenceRegex = Regex("""^\{([^{}]+)}$""")

/** The alpha of a color as `0xAARRGGBB`, and the one of an opaque color. */
private const val AlphaShift: Int = 24
private const val OpaqueAlpha: Long = 0xFF

/** The themes of a Penpot file, and what its tokens and their references are in each one. */
internal class PenpotThemes(private val tokens: PenpotTokens) {

    private val themes: List<PenpotTheme> =
        tokens.themes.ifEmpty {
            listOf(PenpotTheme(name = "Default", group = "", sets = tokens.sets.keys.toList()))
        }

    val groups: List<PenpotThemeGroup> =
        themes.groupBy { it.group }.map { (group, list) -> PenpotThemeGroup(group, list) }

    val combinations: List<PenpotThemeCombination> =
        groups
            .fold(listOf(emptyList<PenpotTheme>())) { selections, group ->
                selections.flatMap { selected -> group.themes.map { selected + it } }
            }
            .map { selected ->
                val sets: List<String> =
                    tokens.sets.keys.filter { set -> selected.any { set in it.sets } }
                PenpotThemeCombination(
                    themes = selected,
                    sets = sets,
                    sourceSets =
                        tokens.sets.keys.filter { set ->
                            set !in sets && selected.any { set in it.sourceSets }
                        },
                )
            }

    /** The group of [selection], which has to have its theme. */
    fun group(selection: PenpotThemeSelection): PenpotThemeGroup {
        val group: PenpotThemeGroup? = groups.firstOrNull { it.name == selection.group }
        if (group != null && group.themes.any { it.name == selection.theme }) return group
        penpotFail(
            "`material3(themeGroup = \"${selection.group}\", theme = \"${selection.theme}\")` is " +
                "not a theme of the Penpot tokens, whose theme groups are $groupNames"
        )
    }

    /** The theme groups with their themes, as `Mode` (`Light`, `Dark`). */
    val groupNames: String = groups.joinToString { group ->
        "`${group.name}` (${group.themes.joinToString { "`${it.name}`" }})"
    }

    /** The tokens of each combination by name. */
    private val themeTokens: Map<PenpotThemeCombination, Map<String, PenpotToken>> =
        combinations.associateWith { combination ->
            tokensOf(combination.sets)
        }

    /** The tokens that the references of each combination read: its source sets count too. */
    private val referableTokens: Map<PenpotThemeCombination, Map<String, PenpotToken>> =
        combinations.associateWith { combination ->
            tokensOf(
                tokens.sets.keys.filter {
                    it in combination.sets || it in combination.sourceSets
                }
            )
        }

    private fun tokensOf(sets: List<String>): Map<String, PenpotToken> =
        sets.flatMap { tokens.sets[it].orEmpty() }.associateBy { it.name }

    /** The combinations that use [token], and not one of the same name of a later set. */
    private fun combinationsOf(token: PenpotToken): List<PenpotThemeCombination> =
        combinations.filter { combination ->
            themeTokens.getValue(combination)[token.name] == token ||
                referableTokens.getValue(combination)[token.name] == token
        }

    /** The theme of each group, by its index, that is the only one which uses [token]. */
    fun fixedThemes(token: PenpotToken): Map<Int, PenpotTheme> {
        val used: List<PenpotThemeCombination> = combinationsOf(token)
        return groups.indices
            .mapNotNull { index ->
                val theme: PenpotTheme? = used.map { it.themes[index] }.distinct().singleOrNull()
                theme?.let { index to it }
            }
            .toMap()
    }

    /** The indexes of the theme groups that change [values]: none if all of them are equal. */
    fun relevantGroups(values: Map<PenpotThemeCombination, *>): List<Int> {
        if (values.values.distinct().size < 2) return emptyList()
        val relevant: List<Int> =
            groups.indices.filter { index ->
                values.any { (first, firstValue) ->
                    values.any { (second, secondValue) ->
                        firstValue != secondValue &&
                            first.themes.indices.all {
                                it == index || first.themes[it] == second.themes[it]
                            }
                    }
                }
            }
        // A token that only some themes use may have no two of them with a single difference.
        val isEnough: Boolean =
            values.entries
                .groupBy { (combination, _) -> relevant.map { combination.themes[it] } }
                .values
                .all { entries -> entries.map { it.value }.distinct().size == 1 }
        return if (isEnough) relevant else groups.indices.toList()
    }

    /** The token that [value], which is of [from], references, or `null` if it is a literal. */
    fun referenceOrNull(from: PenpotToken, value: JsonElement): PenpotReference? {
        val name: String = referencedNameOrNull(from, value) ?: return null
        val used: List<PenpotThemeCombination> = combinationsOf(from)
        val found: Map<PenpotThemeCombination, PenpotToken?> = used.associateWith {
            referableTokens.getValue(it)[name]
        }
        val missing: List<PenpotThemeCombination> = used.filter { found[it] == null }
        if (missing.isNotEmpty()) {
            val where: String =
                if (missing.size == used.size) "which doesn't exist"
                else "which doesn't exist in the themes ${missing.joinToString { it.label }}"
            penpotFail(
                "The Penpot token `${from.name}` of `${from.set}` references `{$name}`, $where"
            )
        }
        val relevant: List<Int> = relevantGroups(found)
        val byTheme: Map<List<PenpotTheme>, PenpotToken> = buildMap {
            found.forEach { (combination, token) ->
                if (token != null) put(relevant.map { combination.themes[it] }, token)
            }
        }
        return PenpotReference(name = name, relevant = relevant, tokens = byTheme)
    }

    private fun referencedNameOrNull(from: PenpotToken, value: JsonElement): String? {
        val text: String = (value as? JsonPrimitive)?.contentOrNull ?: return null
        if (!text.contains("{")) return null
        return ReferenceRegex.find(text.trim())?.groupValues?.get(1)?.trim()
            ?: penpotFail(
                "The Penpot token `${from.name}` of `${from.set}` has the expression " +
                    "`$text`, and only plain references, as `{color.primary}`, are supported"
            )
    }

    /**
     * The names of the shadow tokens that need several layers in some theme, or that reference one
     * that does. They are a `ShadowLayers` in every theme, even in those with a single layer, as a
     * Compose property has a single type.
     */
    val layeredShadows: Set<String> by lazy {
        val shadows: List<PenpotToken> =
            combinations
                .flatMap { themeTokens.getValue(it).values + referableTokens.getValue(it).values }
                .distinct()
                .filter { it.type == "shadow" }
        val layered: MutableSet<String> = mutableSetOf()
        do {
            val found: List<String> =
                shadows
                    .filter { token ->
                        val layers: Int = (token.value as? JsonArray)?.size ?: 1
                        layers > 1 || shadowReferenceOrNull(token) in layered
                    }
                    .map { it.name }
        } while (layered.addAll(found))
        layered
    }

    /**
     * The value of the token [name] in each combination, with its references resolved: the numbers
     * as `Double` and the colors as `0xAARRGGBB`, so the same value is equal however it's written.
     */
    private fun values(name: String): List<Any?> = combinations.map { combination ->
        val found: Map<String, PenpotToken> = referableTokens.getValue(combination)
        fun resolve(element: JsonElement, path: List<String>): Any? =
            when (element) {
                is JsonArray -> element.map { resolve(it, path) }
                is JsonObject -> element.mapValues { resolve(it.value, path) }
                is JsonPrimitive -> {
                    val text: String = element.contentOrNull.orEmpty().trim()
                    val referenced: String? = ReferenceRegex.find(text)?.groupValues?.get(1)?.trim()
                    if (referenced != null) {
                        found[referenced]
                            ?.takeUnless { referenced in path }
                            ?.let { resolve(it.value, path + referenced) }
                    } else {
                        text.removeSuffix("px").toDoubleOrNull()
                            ?: text.removeSuffix("%").toDoubleOrNull()?.div(100)
                            ?: parseColorOrNull(text)
                            ?: text
                    }
                }
            }
        found[name]?.let { resolve(it.value, listOf(name)) }
    }

    /**
     * The token [name] is other than [value] in some theme. A design only shows its value in the
     * themes that are active in Penpot.
     */
    fun canDiffer(name: String, value: Double): Boolean = values(name).any { it != value }

    /** The token [name] is [value] in some theme. */
    fun canBe(name: String, value: Double): Boolean = values(name).any { it == value }

    /** The color token [name] lets what is under it show through in some theme. */
    fun canBeTranslucent(name: String): Boolean =
        values(name).any { color ->
            color is Long && color ushr AlphaShift < OpaqueAlpha
        }

    /** The tokens [first] and [second] have the same value in every theme. */
    fun hasSameValues(first: String, second: String): Boolean = values(first) == values(second)

    /** The token [name] has the same value in every theme. */
    fun isConstant(name: String): Boolean = values(name).distinct().size == 1

    /**
     * The shadow token [name] has some layer in some theme that is [inner], or a drop one if not. A
     * design only shows the layers of the themes that are active in Penpot.
     */
    fun hasShadowLayers(name: String, inner: Boolean): Boolean = combinations.any { combination ->
        val found: Map<String, PenpotToken> = referableTokens.getValue(combination)
        val token: PenpotToken? =
            generateSequence(found[name]) { token -> found[shadowReferenceOrNull(token)] }
                .take(found.size)
                .lastOrNull()
        val value: JsonElement? = token?.value
        val layers: List<JsonElement> = if (value is JsonArray) value else listOfNotNull(value)
        layers.filterIsInstance<JsonObject>().any { it.isTrue("inset") == inner }
    }

    /** The name in `{shadow.raised}`. The reference is checked when the token is generated. */
    private fun shadowReferenceOrNull(token: PenpotToken): String? =
        (token.value as? JsonPrimitive)
            ?.contentOrNull
            ?.let { ReferenceRegex.find(it.trim()) }
            ?.groupValues
            ?.get(1)
            ?.trim()
}
