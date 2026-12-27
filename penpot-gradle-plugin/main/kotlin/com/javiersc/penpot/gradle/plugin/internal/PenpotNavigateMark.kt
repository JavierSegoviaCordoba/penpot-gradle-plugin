package com.javiersc.penpot.gradle.plugin.internal

/** Why [screen] can't be the name of the screen of a `@navigate`, or null if it can. */
internal fun PenpotMarks.Companion.navigateError(screen: String): String? {
    val name: String = screen.replace(WidthSuffix, "")
    return when {
        name.isBlank() ->
            "has no screen: write the name of the one that it goes to, as " +
                "`${PenpotMarks.said(PenpotMarks.Navigate, "Payments · Card")}`"
        name != screen ->
            "has a width, and a link goes to the screen at both: write " +
                "`${PenpotMarks.said(PenpotMarks.Navigate, name)}`"
        else -> null
    }
}

/** The width of a board, as the one of `Home [wide]`. */
internal val WidthSuffix: Regex = Regex("""\s*\[(narrow|wide)]\s*$""")
