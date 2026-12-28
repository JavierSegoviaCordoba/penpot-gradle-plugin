package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotStringKeys

/**
 * The strings of Blueprint found by what they say in the language of the design, for the words that
 * have no key in it: the examples of the data, and what a clicked layer is for who can't see it.
 *
 * When several strings say a word in different ways in another language, as `Open`, it is the one
 * whose key is that word, `open`, and not `shop.open`. Without it the word isn't here: nobody has
 * said which one of them it is.
 */
internal class BlueprintSameWords(private val strings: BlueprintStringsReader) {

    /** A string, with what it says in the other languages. */
    class Same(val key: String, val words: Map<String, BlueprintWords>)

    private val found: Map<String, Same> by lazy {
        strings.all
            .flatMap(::translated)
            .groupBy({ (words, _) -> words }, { (_, same) -> same })
            .mapNotNull { (words, same) -> chosen(words, same)?.let { words to it } }
            .toMap()
    }

    val languages: Set<String>
        get() = found.values.flatMap { it.words.keys }.toSet()

    fun find(words: String): Same? = found[words]

    private fun chosen(words: String, same: List<Same>): Same? =
        if (same.distinctBy { it.words }.size == 1) same.minBy { it.key }
        else
            same.firstOrNull {
                PenpotStringKeys.normalized(it.key) == PenpotStringKeys.ofText(words)
            }

    /** The strings of a file with a translation, without the ones with data or a quantity. */
    private fun translated(file: BlueprintStrings): List<Pair<String, Same>> {
        val design: String = file.languages.first()
        return file.words.mapNotNull { (key, all) ->
            val words: String = all[design]?.takeIf(::isWhole)?.main ?: return@mapNotNull null
            val others: Map<String, BlueprintWords> = all.filter { (language, it) ->
                language != design && isWhole(it)
            }
            if (others.isEmpty()) null else words to Same(key, others)
        }
    }

    /** If the app puts nothing in the [words], and all of them have the same look. */
    private fun isWhole(words: BlueprintWords): Boolean =
        !words.isPlural &&
            words.main.isNotBlank() &&
            "{" !in words.main &&
            !BlueprintTemplate.hasLooks(words.main)
}
