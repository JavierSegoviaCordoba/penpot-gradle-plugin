package com.javiersc.penpot.gradle.plugin.internal

internal fun PenpotComposeGenerator.themeTokens(
    combination: PenpotThemeCombination
): List<ThemeToken> {
    val resolved: MutableMap<String, PenpotToken> = linkedMapOf()
    for (set in combination.sets) {
        for (token in tokens.sets[set].orEmpty()) {
            val previous: PenpotToken? = resolved[token.name]
            if (previous != null) checkOverride(combination, previous, token)
            resolved[token.name] = token
        }
    }
    return resolved.values.mapNotNull { token ->
        val kind: ThemeKind = kindOrWarn(token) ?: return@mapNotNull null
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
 * Penpot resolves a token that several active sets have by set order, whatever their types, but a
 * Compose property has a single type.
 */
internal fun PenpotComposeGenerator.checkOverride(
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

internal fun PenpotComposeGenerator.kindOrWarn(token: PenpotToken): ThemeKind? {
    val kind: ThemeKind? = kindOf(token)
    if (kind == null && warnedTypes.add("${token.type}:${token.name}")) {
        warnings +=
            "The Penpot token `${token.name}` is skipped: Compose has no type for " +
                "`${token.type}` tokens"
    }
    return kind
}

/** The properties of each group, which every theme must have, with the same kind. */
internal fun PenpotComposeGenerator.checkGroups(
    themeTokens: Map<PenpotThemeCombination, List<ThemeToken>>
): Map<String, Map<String, ThemeKind>> {
    val groups: MutableMap<String, MutableMap<String, ThemeKind>> = sortedMapOf()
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
            val previous: ThemeKind? = properties.put(themeToken.property, themeToken.kind)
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
internal fun PenpotComposeGenerator.checkNames(
    groups: Map<String, Map<String, ThemeKind>>,
    folders: List<ThemeTokenFolder>,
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
                    groups.values.any { ThemeKind.ShadowLayers in it.values }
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
 * Each token class has one instance per combination of the theme groups that change it, so a class
 * that only the `Mode` group changes has a `Light` and a `Dark` instance, whatever the other groups
 * are.
 */
internal fun PenpotComposeGenerator.classInstances(
    folder: ThemeTokenFolder,
    tokens: Map<PenpotThemeCombination, List<ThemeToken>>,
): ThemeClassInstances {
    fun List<ThemeToken>.inFolder(name: String): List<ThemeToken> = filter {
        it.property.startsWith("$name.")
    }
        .map { it.copy(property = it.property.removePrefix("$name.")) }
    // Each folder has its own instances, so only what a theme changes is in several ones
    val inside: Map<String, ThemeClassInstances> =
        folder.folders.mapValues { (name, child) ->
            classInstances(child, tokens.mapValues { (_, list) -> list.inFolder(name) })
        }
    fun arguments(combination: PenpotThemeCombination, scope: ThemeScope): String = buildString {
        tokens
            .getValue(combination)
            .filter { it.property in folder.tokens }
            .sortedBy { it.property }
            .forEach { appendLine("    ${it.property} = ${read(it.token, it.kind, scope)},") }
        inside.forEach { (name, child) ->
            val selected: List<PenpotTheme> = child.relevant.map { combination.themes[it] }
            val instance: ThemeInstance = child.instances.getValue(selected)
            appendLine("    $name = ${read(instance, scope)},")
        }
    }
    val relevant: List<Int> =
        themes.relevantGroups(combinations.associateWith { arguments(it, ThemeScope()) })
    val instances: Map<List<PenpotTheme>, ThemeInstance> =
        combinations
            .groupBy { combination -> relevant.map { combination.themes[it] } }
            .mapValues { (selected, list) ->
                val scope = ThemeScope(fixed = relevant.zip(selected).toMap())
                val arguments: String = arguments(list.first(), scope)
                ThemeInstance(instanceName(selected, folder), scope, arguments)
            }
    return ThemeClassInstances(
        relevant = relevant,
        instances = instances,
        type = folder.className,
        inside = inside.values.toList(),
    )
}

/** The constructor of [folder] can't have more parameters than the JVM allows. */
internal fun PenpotComposeGenerator.checkSlots(folder: ThemeTokenFolder) {
    val slots: Int = OwnSlots + folder.tokens.values.sumOf { it.slots } + folder.folders.size
    if (slots <= MaxSlots) return
    problem(
        "The Penpot folder `${folder.name}` has ${folder.tokens.size} tokens, which are too " +
            "many for a class: they take $slots slots of its constructor, and the JVM has " +
            "$MaxSlots. Group some of them in folders in Penpot, as " +
            "`${folder.name}.map.${folder.tokens.keys.first()}`"
    )
}

internal fun PenpotComposeGenerator.groupClass(group: String): String =
    "$name${group.toPascalName()}"

internal fun PenpotComposeGenerator.groupProperty(group: String): String = group.toCamelName()

internal fun PenpotComposeGenerator.local(group: String): String = "Local${groupClass(group)}"

internal fun PenpotComposeGenerator.enumName(group: PenpotThemeGroup): String = group.enumName(name)

internal fun PenpotComposeGenerator.parameter(group: PenpotThemeGroup): String = group.parameter

internal fun PenpotComposeGenerator.themeEntry(theme: PenpotTheme): String = theme.entryName

internal fun PenpotComposeGenerator.instanceName(
    selected: List<PenpotTheme>,
    folder: ThemeTokenFolder,
): String =
    selected.joinToString("") { themeEntry(it) }.ifEmpty { "Default" } +
        name +
        folder.path.joinToString("") {
            it.removeSurrounding("`").replaceFirstChar(Char::uppercaseChar)
        }

/** The name of [value]: a function's starts in lowercase. */
internal fun PenpotComposeGenerator.kotlinName(value: ThemeValue): String =
    if (value.isFunction) value.name.replaceFirstChar(Char::lowercaseChar) else value.name

/** The start of [value], as `val Name: Type =` or `fun name(mode: SampleMode): Type =`. */
internal fun PenpotComposeGenerator.signature(
    value: ThemeValue,
    visibility: String,
    type: String,
): String {
    if (!value.isFunction) return "$visibility val ${value.name}: $type ="
    val groups: List<PenpotThemeGroup> = value.groups.map { themeGroups[it] }
    val clashing: PenpotThemeGroup? = groups.firstOrNull { parameter(it) == FontsParameter }
    if (value.fonts && clashing != null) {
        themeFail(
            "The `${clashing.name}` theme group has the Kotlin name `$FontsParameter`, which " +
                "the generated code uses for the font families: rename it in Penpot"
        )
    }
    val parameters: List<String> =
        groups.map { "${parameter(it)}: ${enumName(it)}" } +
            listOfNotNull("$FontsParameter: $fontsClass".takeIf { value.fonts })
    return "$visibility fun ${kotlinName(value)}(${parameters.joinToString()}): $type ="
}

internal fun PenpotComposeGenerator.defaultOf(group: PenpotThemeGroup): String {
    val enum: String = enumName(group)
    return if (group.isLightDark()) {
        imports += ThemeImports.IsSystemInDarkTheme
        val dark: String = themeEntry(group.themes.first { it.name.equals("dark", true) })
        val light: String = themeEntry(group.themes.first { it.name.equals("light", true) })
        "if (isSystemInDarkTheme()) $enum.$dark else $enum.$light"
    } else {
        "$enum.${themeEntry(group.themes.first())}"
    }
}

/** A `when` on the [relevant] theme groups, nested, with [leaf] for each selection. */
internal fun PenpotComposeGenerator.selection(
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
            val branch: String = selection(relevant.drop(1), "$indent    ", selected + theme, leaf)
            appendLine("$indent    ${enumName(group)}.${themeEntry(theme)} -> $branch")
        }
        append("$indent}")
    }
}

internal fun PenpotComposeGenerator.baseName(token: PenpotToken): String =
    token.set.toPascalName() + token.name.toPascalName()
