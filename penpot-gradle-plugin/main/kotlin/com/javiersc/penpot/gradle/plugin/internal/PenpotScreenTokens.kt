package com.javiersc.penpot.gradle.plugin.internal

/** A token of the theme, as `SampleTheme.space.xs` for `space.xs`, if it exists. */
internal fun PenpotScreenWriter.token(name: String, what: String): String? {
    if (name !in generator.tokenNames) {
        problem(
            PenpotScreenRule.Tokens,
            "$what has the token `$name`, which isn't in the design system",
        )
        return null
    }
    return "${generator.theme}.${PenpotTokenFolder.path(name)}"
}
