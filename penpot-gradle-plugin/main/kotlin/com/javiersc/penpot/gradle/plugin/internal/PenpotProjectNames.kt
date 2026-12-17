package com.javiersc.penpot.gradle.plugin.internal

/**
 * The name of a project in PascalCase, the default name of the theme: `sample-design` and
 * `sampleDesign` are `SampleDesign`.
 */
internal fun String.pascalCase(): String =
    replace(Regex("""((?<=\p{Ll})\p{Lu}|\p{Lu}(?=\p{Ll}))"""), " $1")
        .replace(Regex("""[\W_]"""), " ")
        .split(" ")
        .filter(String::isNotEmpty)
        .joinToString("") { word -> word.lowercase().replaceFirstChar(Char::uppercaseChar) }
