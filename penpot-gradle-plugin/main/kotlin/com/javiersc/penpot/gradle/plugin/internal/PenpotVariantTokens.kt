package com.javiersc.penpot.gradle.plugin.internal

internal fun PenpotVariantWriter.token(
    shape: PenpotShape,
    key: String,
    kind: PenpotTokenKind,
    missing: () -> String,
): String? = tokenReference(shape, shape.tokens[key], kind, key, missing)

/** How the generated code reads [tokenName] from the theme, or null with a problem. */
internal fun PenpotVariantWriter.tokenReference(
    shape: PenpotShape,
    tokenName: String?,
    kind: PenpotTokenKind,
    key: String,
    missing: () -> String = { "${shape.prefix()}`$key` has no token: apply one" },
): String? {
    if (tokenName == null) {
        problem(PenpotComponentRule.Tokens, missing())
        return null
    }
    val token: PenpotToken? = generator.tokensByName[tokenName]
    if (token == null) {
        problem(
            PenpotComponentRule.Tokens,
            "${shape.prefix()}the token `$tokenName` of `$key` is not in the tokens " +
                "file: update the file, or apply another token",
        )
        return null
    }
    if (token.type !in kind.types) {
        problem(
            PenpotComponentRule.Tokens,
            "${shape.prefix()}the token `$tokenName` of `$key` is a `${token.type}` " +
                "token: apply a ${kind.description} token",
        )
        return null
    }
    if (kind == PenpotTokenKind.Color && writing.marks.calendar == PenpotCalendarView.Month) {
        PenpotMonthTokens.of(tokenName)?.let {
            return monthReference(shape, it)
        }
    }
    return themeReference(tokenName)
}

/** How the card reads a color that changes with the month: see [monthColors]. */
internal fun PenpotVariantWriter.monthReference(
    shape: PenpotShape,
    tokens: PenpotMonthTokens,
): String? {
    val missing: List<String> = tokens.names.filter { generator.tokensByName[it] == null }
    if (missing.isNotEmpty()) {
        problem(
            PenpotComponentRule.Tokens,
            "${shape.prefix()}its color is the one of a month, `${tokens.pattern}`, " +
                "but there is no ${missing.joinToString(" nor ") { "`$it`" }}: add it",
        )
        return null
    }
    val folder: String = monthColors ?: tokens.folder.also { monthColors = it }
    if (folder != tokens.folder || generator.monthColorsType(folder) == null) {
        problem(
            PenpotComponentRule.Tokens,
            if (folder != tokens.folder) {
                "${shape.prefix()}its color is one of the months of " +
                    "`${tokens.folder}`, and others are of `$folder`: use one folder"
            } else {
                "${shape.prefix()}its color is the one of a month, " +
                    "`${tokens.pattern}`, but the folders of `$folder` don't have " +
                    "the same color tokens: give them all the same ones"
            },
        )
        return null
    }
    return "${PenpotCalendarCode.MonthColors}.${tokens.name.toCamelName()}"
}

internal fun PenpotVariantWriter.themeReference(tokenName: String): String =
    "${generator.theme}.${PenpotTokenFolder.path(tokenName)}"
