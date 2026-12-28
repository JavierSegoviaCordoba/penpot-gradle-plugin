package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotStringEntry
import com.javiersc.penpot.gradle.plugin.internal.PenpotStringForm
import com.javiersc.penpot.gradle.plugin.internal.PenpotStringKeys
import com.javiersc.penpot.gradle.plugin.internal.PenpotStringValue

/** What the strings of the design say in the other languages that Blueprint has. */
internal class BlueprintTranslations(
    private val strings: BlueprintStringsReader,
    private val problems: BlueprintProblems,
) {
    /** A string, with the names of its data in the order of the code, as `%1`. */
    private class Used(val names: List<String>, val words: Map<String, BlueprintWords>)

    private val used: MutableMap<String, Used> = sortedMapOf()

    private val sameWords = BlueprintSameWords(strings)

    /** The languages, without the one of the design, by the name that their resources have. */
    val languages: Set<String>
        get() =
            (used.values.flatMap { it.words.keys } + sameWords.languages.map(::qualifier))
                .toSortedSet()

    /** The key of the string that says the [words] of an example, null if none is translated. */
    fun keyOf(words: String): String? =
        sameWords.find(words)?.key?.let(PenpotStringKeys::normalized)

    /** The text of [place] says the string [key], with its data in [form]. */
    fun use(key: String, form: PenpotStringForm?, place: BlueprintPlace) {
        val file: BlueprintFile = place.layer.file
        val all: Map<String, BlueprintWords> = strings.find(key, file) ?: return
        val design: String = strings.of(file).languages.first()
        val names: List<String> = form?.names.orEmpty()
        val others: Map<String, BlueprintWords> =
            all.filterKeys { it != design }.filterValues { it.main.isNotBlank() }
        val right: Map<String, BlueprintWords> = others.filter { (language, words) ->
            isRight(key, language, words, form, place)
        }
        used.getOrPut(PenpotStringKeys.normalized(key)) {
            Used(names, right.mapKeys { (language, _) -> qualifier(language) })
        }
    }

    /** If the [words] of a translation have the same data as the string of the design. */
    private fun isRight(
        key: String,
        language: String,
        words: BlueprintWords,
        form: PenpotStringForm?,
        place: BlueprintPlace,
    ): Boolean {
        val names: Set<String> = form?.names.orEmpty().toSet()
        val there: Set<String> = words.forms.values.flatMap(::dataOf).toSet()
        val lost: Set<String> = names - dataOf(words.main).toSet()
        val added: Set<String> = there - names
        fun written(data: Set<String>): String = data.joinToString(" and ") { "`{$it}`" }
        val why: String? =
            when {
                words.isPlural && form?.one == null ->
                    "changes with a number, and the one of the design doesn't"
                !words.isPlural && form?.one != null ->
                    "doesn't change with a number, and the one of the design does"
                lost.isNotEmpty() -> "doesn't have ${written(lost)}, which the design has"
                added.isNotEmpty() -> "has ${written(added)}, which the design doesn't have"
                else -> null
            }
        if (why != null) problems.fault(place, "the string `$key` in `$language` $why")
        if (words.forms.values.any(BlueprintTemplate::hasLooks)) {
            problems.warning(
                place,
                "the string `$key` in `$language` has words with their own look, and the code " +
                    "draws the whole translation with the one of the text",
            )
        }
        return why == null
    }

    private fun dataOf(template: String): List<String> =
        PenpotStringForm(one = null, BlueprintTemplate.form(template)).names

    /** What the [entries] of the design say in [language], by key, as their resources have it. */
    fun of(language: String, entries: List<PenpotStringEntry>): Map<String, PenpotStringValue> =
        entries
            .mapNotNull { entry ->
                val string: Used = used[entry.key] ?: same(entry) ?: return@mapNotNull null
                val words: BlueprintWords = string.words[language] ?: return@mapNotNull null
                entry.key to
                    PenpotStringValue(
                        words.forms.mapValues { (_, text) -> resource(text, string.names, entry) }
                    )
            }
            .toMap()

    /** What says the words of an [entry] whose text has no key in Blueprint. */
    private fun same(entry: PenpotStringEntry): Used? =
        entry
            .takeIf { it.one == null }
            ?.let { sameWords.find(it.text) }
            ?.let { same -> Used(emptyList(), same.words.mapKeys { qualifier(it.key) }) }

    /** The [template] with its data as the [entry] of the design has it, as `%1$d`. */
    private fun resource(
        template: String,
        names: List<String>,
        entry: PenpotStringEntry,
    ): String {
        val numbers: Set<String> =
            names
                .filterIndexed { index, _ ->
                    listOfNotNull(entry.one, entry.text).any { "%${index + 1}\$d" in it }
                }
                .toSet()
        val text: String =
            names.foldIndexed(BlueprintTemplate.form(template)) { index, text, name ->
                text.replace("{$name}", "%${index + 1}$${if (name in numbers) "d" else "s"}")
            }
        return PenpotStringValue.written(text)
    }

    companion object {
        /** The name of a [language] in the resources, as `pt-rBR` for `pt-BR`. */
        fun qualifier(language: String): String {
            val parts: List<String> = language.split("-", "_")
            val region: String = parts.drop(1).firstOrNull() ?: return parts.first()
            return "${parts.first()}-r${region.uppercase()}"
        }
    }
}
