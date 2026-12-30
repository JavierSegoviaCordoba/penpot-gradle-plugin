package com.javiersc.penpot.gradle.plugin.internal.blueprint

/** What Blueprint says of a file, and not of its layers. */
internal class BlueprintStrings(
    /** The languages, the one of the design first. */
    val languages: List<String>,
    /** What each string says in each language, by its key. */
    val words: Map<String, Map<String, BlueprintWords>>,
)

/** What a string says in a language: the text of each quantity, or only the one of [Whole]. */
internal data class BlueprintWords(val forms: Map<String, String>) {

    val isPlural: Boolean = Whole !in forms

    /** The one that every string has. */
    val main: String = forms[Whole] ?: forms.getValue(Other)

    companion object {
        const val Whole: String = ""
        const val One: String = "one"
        const val Other: String = "other"

        /** The quantities that a language can tell apart. */
        val Quantities: List<String> = listOf("zero", One, "two", "few", "many", Other)
    }
}

/**
 * Reads the languages and the strings of the [files], where each layer finds the ones of its file.
 */
internal class BlueprintStringsReader(
    files: List<BlueprintFile>,
    private val problems: BlueprintProblems,
) {
    /** By the id of the file and not by the file: what the strings say outlives the files. */
    private val read: Map<String, BlueprintStrings> = files.associate { it.id to strings(it) }

    /** The strings of each file. */
    val all: Collection<BlueprintStrings>
        get() = read.values

    fun of(file: BlueprintFile): BlueprintStrings = read.getValue(file.id)

    /** What the string [key] says, in [file] or in another one of the design, as its library. */
    fun find(key: String, file: BlueprintFile): Map<String, BlueprintWords>? =
        of(file).words[key] ?: all.firstNotNullOfOrNull { it.words[key] }

    private fun strings(file: BlueprintFile): BlueprintStrings {
        val words: MutableMap<String, Map<String, BlueprintWords>> = sortedMapOf()
        var languages: List<String> = listOf(DesignLanguage)
        file.data.forEach { (key, text) ->
            try {
                when {
                    key == "languages" -> languages = languages(BlueprintValue.parse(text))
                    key.startsWith(StringPrefix) ->
                        words[key.removePrefix(StringPrefix)] =
                            BlueprintValue.parse(text).map().mapValues { words(it.value) }
                    // The boards say the screens, and the others are of the programs that write
                    key.startsWith(ScreenPrefix) || key in Others -> Unit
                    else ->
                        throw BlueprintValueException("this version of the plugin doesn't know it")
                }
            } catch (exception: BlueprintValueException) {
                problems.unreadable("the Penpot file `${file.name}`", key, exception.message)
            }
        }
        return BlueprintStrings(languages, words)
    }

    private fun languages(value: BlueprintValue): List<String> =
        value
            .list()
            .map { language ->
                language.string().also {
                    if (!Language.matches(it)) {
                        language.fail("is `$it`, and it has to be a language, as `es` or `pt-BR`")
                    }
                }
            }
            .ifEmpty { value.fail("has no language: the first one is the one of the design") }

    private fun words(value: BlueprintValue): BlueprintWords =
        if (value.isText) BlueprintWords(mapOf(BlueprintWords.Whole to value.string()))
        else
            value.fields().run {
                get(BlueprintWords.Other)
                val forms: Map<String, String> =
                    BlueprintWords.Quantities.mapNotNull { quantity ->
                            find(quantity)?.let { quantity to it.string() }
                        }
                        .toMap()
                only(BlueprintWords(forms))
            }

    private companion object {
        /** The one of a design that doesn't say it. */
        const val DesignLanguage: String = "en"
        const val StringPrefix: String = "string:"
        const val ScreenPrefix: String = "screen:"
        val Others: Set<String> = setOf("version", "revision", "program")

        /** The resources of Compose only tell apart the language and its region. */
        val Language: Regex = Regex("[a-z]{2,3}([-_]([a-zA-Z]{2}|[0-9]{3}))?")
    }
}
