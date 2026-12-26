package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The value of [token], a function if it depends on the themes or on the fonts. */
internal fun PenpotComposeGenerator.declaration(
    token: PenpotToken,
    kind: ThemeKind,
): ThemeDeclaration =
    declarations.getOrPut(token) {
        resolving(token) {
            importsFor(kind)
            val scope = ThemeScope(fixed = themes.fixedThemes(token))
            val expression: String = expression(token, kind, token.value, token.name, scope)
            ThemeDeclaration(baseName(token), scope, config.tokenVisibility, kind, expression)
        }
    }

/** Runs [block], which follows the references of [token], unless they come back to it. */
internal fun <T> PenpotComposeGenerator.resolving(token: PenpotToken, block: () -> T): T {
    if (token in resolving) {
        val cycle: List<PenpotToken> = resolving.dropWhile { it != token } + token
        themeFail(
            "The Penpot tokens ${cycle.joinToString(" -> ") { "`${it.name}`" }} reference " +
                "each other, so they have no value"
        )
    }
    resolving += token
    return block().also { resolving.removeAt(resolving.lastIndex) }
}

/** Reads [value] from [scope], which needs the same themes and fonts. */
internal fun PenpotComposeGenerator.read(value: ThemeValue, scope: ThemeScope): String {
    if (value is ThemeDeclaration) scope.references += value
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
internal fun PenpotComposeGenerator.read(
    token: PenpotToken,
    kind: ThemeKind,
    scope: ThemeScope,
): String =
    when {
        kind == ThemeKind.FontFamily -> family(token, scope)
        kind == ThemeKind.ShadowLayers && kindOf(token) == ThemeKind.Shadow -> layers(token, scope)
        else -> read(declaration(token, kind), scope)
    }

/**
 * The value of [reference], which [what] of [from] has: the token itself, or the function that
 * selects it by theme.
 */
internal fun PenpotComposeGenerator.reference(
    from: PenpotToken,
    kind: ThemeKind,
    reference: PenpotReference,
    what: String,
    scope: ThemeScope,
): String {
    reference.tokens.values.forEach { referenced ->
        val referencedKind: ThemeKind? = kindOf(referenced)
        val isLayer: Boolean = kind == ThemeKind.ShadowLayers && referencedKind == ThemeKind.Shadow
        if (referencedKind != kind && !isLayer) {
            themeFail(
                "`$what` of the Penpot token `${from.name}` references " +
                    "`${referenced.name}`, a `${referenced.type}` token"
            )
        }
    }
    if (reference.relevant.isEmpty()) return read(reference.tokens.values.single(), kind, scope)
    val selector: ThemeDeclaration =
        selectors.getOrPut(reference to kind) { selector(from, kind, reference) }
    return read(selector, scope)
}

/**
 * The function that selects the token of a reference that is a different one in each theme, as
 * `colorGlassOf(mode)` for `{color.glass}`.
 */
internal fun PenpotComposeGenerator.selector(
    from: PenpotToken,
    kind: ThemeKind,
    reference: PenpotReference,
): ThemeDeclaration {
    importsFor(kind)
    val scope = ThemeScope()
    val expression: String =
        selection(reference.relevant, indent = "    ") { selected ->
            val token: PenpotToken? = reference.tokens[selected]
            if (token != null) {
                val branch = ThemeScope(fixed = reference.relevant.zip(selected).toMap())
                read(token, kind, branch).also { scope.add(branch) }
            } else {
                "error(\"No token of this theme reads `${reference.name}`\")"
            }
        }
    scope.groups += reference.relevant
    val isLayers: Boolean =
        kind == ThemeKind.ShadowLayers && reference.name !in themes.layeredShadows
    val base: String = reference.name.toPascalName() + if (isLayers) "LayersOf" else "Of"
    // The same reference can be other tokens for the ones of another set.
    val ofSet: String = base + from.set.toPascalName()
    val names: Sequence<String> =
        sequenceOf(base, ofSet) + generateSequence(2) { it + 1 }.map { "$ofSet$it" }
    val used: Set<String> = selectors.values.map { it.name }.toSet()
    return ThemeDeclaration(names.first { it !in used }, scope, "private", kind, expression)
}

internal fun PenpotComposeGenerator.family(token: PenpotToken, scope: ThemeScope): String =
    resolving(token) { family(token, token.value, token.name, scope) }

internal fun PenpotComposeGenerator.family(
    token: PenpotToken,
    value: JsonElement,
    what: String,
    scope: ThemeScope,
): String {
    // Penpot saves a font family as a list, even if it is a reference.
    val single: JsonElement = (value as? JsonArray)?.singleOrNull() ?: value
    val reference: PenpotReference? = themes.referenceOrNull(token, single)
    if (reference != null) return reference(token, ThemeKind.FontFamily, reference, what, scope)
    val family: String =
        familyNameOrNull(value)
            ?: themeFail("The Penpot ${token.type} token `${token.name}` has no font family")
    scope.fonts = true
    return "$FontsParameter.${families.getValue(family)}"
}

/** [token], a shadow of a single layer, for one that needs several in some theme. */
internal fun PenpotComposeGenerator.layers(token: PenpotToken, scope: ThemeScope): String {
    val reference: PenpotReference? = themes.referenceOrNull(token, token.value)
    if (reference != null) {
        return resolving(token) {
            reference(token, ThemeKind.ShadowLayers, reference, token.name, scope)
        }
    }
    val value: JsonElement = token.value
    val layer: JsonElement? = if (value is JsonArray) value.singleOrNull() else value
    val shadow = "listOf(${read(declaration(token, ThemeKind.Shadow), scope)})"
    return if ((layer as? JsonObject)?.isInset == true) {
        "$shadowLayersClass(drop = emptyList(), inner = $shadow)"
    } else {
        "$shadowLayersClass(drop = $shadow, inner = emptyList())"
    }
}

internal fun PenpotComposeGenerator.familyNameOrNull(value: JsonElement): String? =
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
