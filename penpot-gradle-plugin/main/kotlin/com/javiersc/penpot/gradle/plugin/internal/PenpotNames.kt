package com.javiersc.penpot.gradle.plugin.internal

import java.text.Normalizer

/**
 * The words of a Penpot name: `on-primary` is `on`, `primary`, and `type.body-sm` is `type`... The
 * letters of any language are in the names of Kotlin, as in `botón`.
 */
internal fun String.words(): List<String> =
    Normalizer.normalize(this, Normalizer.Form.NFC).split(NoName).filter(String::isNotEmpty)

private val NoName: Regex = Regex("""[^\p{L}\p{Nd}]+""")

/**
 * Joins words keeping numbers apart (`slate-700-5` is `slate700_5`, not `slate7005`). A token name
 * that starts with a number fails before, so it is renamed in Penpot.
 */
private fun List<String>.join(first: (String) -> String): String = buildString {
    this@join.forEachIndexed { index, word ->
        val previous: Char? = lastOrNull()
        if (previous != null && previous.isDigit() && word.first().isDigit()) append("_")
        append(if (index == 0) first(word) else word.capitalized())
    }
}

private fun String.capitalized(): String = replaceFirstChar(Char::uppercaseChar)

private fun String.decapitalized(): String = replaceFirstChar(Char::lowercaseChar)

/** `on-primary` → `onPrimary`, `map.slate-700` → `mapSlate700`. */
internal fun String.toCamelName(): String = words().join { it.decapitalized() }.escapedKeyword()

/**
 * The name of a parameter from the names of its layers: one that starts with a number, as a title
 * `2026`, is `value2026`.
 */
internal fun String.toParameterName(): String =
    toCamelName().let { if (it.firstOrNull()?.isDigit() == true) "value$it" else it }

/** The name of an icon or an image, which can start with a number: `24h` → `_24h`. */
internal fun String.toDrawingName(): String =
    toCamelName().let { if (it.firstOrNull()?.isDigit() == true) "_$it" else it }

/** `color/light` → `ColorLight`, `color.on-primary` → `ColorOnPrimary`. */
internal fun String.toPascalName(): String = words().join { it.capitalized() }

private val HardKeywords: Set<String> =
    setOf(
        "as",
        "break",
        "class",
        "continue",
        "do",
        "else",
        "false",
        "for",
        "fun",
        "if",
        "in",
        "interface",
        "is",
        "null",
        "object",
        "package",
        "return",
        "super",
        "this",
        "throw",
        "true",
        "try",
        "typealias",
        "typeof",
        "val",
        "var",
        "when",
        "while",
    )

/** This text in the code, as `"|"`. */
internal fun String.kotlinLiteral(): String =
    "\"" +
        replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$").replace("\n", "\\n") +
        "\""

internal fun String.escapedKeyword(): String = if (isKeyword()) "`$this`" else this

internal fun String.isKeyword(): Boolean = this in HardKeywords

/**
 * Expands the size abbreviations of a camel name to Material's words, so `displayLg` matches
 * `displayLarge` and `sm` matches `small`.
 */
internal fun String.expandSizes(): String {
    val parts: List<String> = split(Regex("(?=[A-Z])"))
    return parts
        .mapIndexed { index, part ->
            val expanded: String =
                when (part.lowercase()) {
                    "xs" -> "extraSmall"
                    "sm" -> "small"
                    "md" -> "medium"
                    "lg" -> "large"
                    "xl" -> "extraLarge"
                    else -> part
                }
            if (index == 0) expanded.decapitalized() else expanded.capitalized()
        }
        .joinToString("")
}
