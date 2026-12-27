package com.javiersc.penpot.gradle.plugin.internal

import java.text.Normalizer

/** The names of the strings in the resources. */
internal object PenpotStringKeys {

    /** The most words and letters of a label whose key is its text. */
    private const val SharedWords: Int = 3
    private const val SharedLetters: Int = 28

    /** The words of the key of a longer text that has no other name. */
    private const val TextWords: Int = 6

    /** Signs that a key says, so `+ Add` and `Add` are different ones. */
    private val Signs: Map<String, String> =
        mapOf("+" to "plus", "−" to "minus", "&" to "and", "%" to "percent", "€" to "euro")

    fun isShared(text: String): Boolean =
        text.length <= SharedLetters && text.trim().split(Regex("""\s+""")).size <= SharedWords

    /** The key of a text, as `forgot_password` for `Forgot password?`; empty without letters. */
    fun ofText(text: String): String =
        words(Signs.entries.fold(text) { result, (sign, word) -> result.replace(sign, " $word ") })
            .take(TextWords)
            .joinToString("_")
            .safe()

    /** The key of some names, as `payments_record_hint`. */
    fun ofNames(names: List<String>): String = names.flatMap(::words).joinToString("_").safe()

    /** A key written by hand, as `payments_record` for `payments.record`. */
    fun normalized(key: String): String = key.replace(Regex("[.-]"), "_").safe()

    private fun words(text: String): List<String> =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+|['’]"""), "")
            .lowercase()
            .words()

    /** A key is a property of Kotlin too, so it can't be `continue` nor start with a number. */
    private fun String.safe(): String =
        if (isNotEmpty() && (first().isDigit() || isKeyword())) "text_$this" else this
}
