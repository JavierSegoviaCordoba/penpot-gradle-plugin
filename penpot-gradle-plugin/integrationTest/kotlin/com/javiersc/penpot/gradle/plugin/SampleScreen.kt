package com.javiersc.penpot.gradle.plugin

/** What Penpot Blueprint says of the screen of a board, besides its name and its size. */
internal data class SampleScreen(
    val isUnderConstruction: Boolean = false,
    val isOpenedFromOutside: Boolean = false,
    /** What opens it from outside the app, as `A link of an email`. */
    val opener: String? = null,
    val title: String? = null,
) {
    /** The `screen` of the board with this [name], as `Share (dialog) [wide]`. */
    fun json(name: String): String {
        val (screen: String, kind: String, size: String) =
            checkNotNull(Board.matchEntire(name)) { "`$name` isn't the name of a screen" }
                .destructured
        return listOfNotNull(
                "\"name\": \"$screen\"",
                "\"size\": \"$size\"",
                "\"opens\": \"${kind.ifEmpty { "page" }}\"",
                "\"underConstruction\": true".takeIf { isUnderConstruction },
                "\"outside\": ${opener?.let { "\"$it\"" } ?: "true"}"
                    .takeIf { isOpenedFromOutside || opener != null },
                title?.let { "\"title\": \"$it\"" },
            )
            .joinToString(prefix = "{", postfix = "}")
    }

    private companion object {
        val Board: Regex = Regex("""(.+?)(?: \((\w+)\))? \[(wide|narrow)]""")
    }
}
