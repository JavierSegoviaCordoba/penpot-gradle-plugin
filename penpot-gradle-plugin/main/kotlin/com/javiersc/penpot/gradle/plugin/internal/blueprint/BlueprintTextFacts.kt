package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotStringForm
import com.javiersc.penpot.gradle.plugin.internal.PenpotStringKeys
import com.javiersc.penpot.gradle.plugin.internal.PenpotStringRules
import com.javiersc.penpot.gradle.plugin.internal.PenpotTextChoice
import com.javiersc.penpot.gradle.plugin.internal.PenpotTextRule

/** What the generation knows of what Blueprint says of a text: a string, with its data, or data. */
internal class BlueprintTextFacts(
    private val reader: BlueprintReader,
    private val strings: BlueprintStringsReader,
    private val translations: BlueprintTranslations,
    private val problems: BlueprintProblems,
) {

    /** What the text of [place] is, or null if nobody has said it. */
    fun of(place: BlueprintPlace): PenpotTextChoice? = of(place.layer, place)

    /** What the layer that the one of [place] copies is, or null if nobody has said it. */
    fun ofOrigin(place: BlueprintPlace): PenpotTextChoice? =
        reader.origin(place.layer)?.let { of(it, place = null) }

    /** The problems are told where they are said, in [place], and not in each copy. */
    private fun of(layer: BlueprintLayer, place: BlueprintPlace?): PenpotTextChoice? {
        val seen: BlueprintSeen = reader.see(layer)
        val text: BlueprintText = seen.find<BlueprintText>() ?: return null
        val sayer: BlueprintLayer = seen.sayers.getValue(BlueprintKey.Text)
        return when {
            text is BlueprintText.Data -> if (text.isNumber) Number else Data
            text !is BlueprintText.Fixed -> null
            sayer === layer -> fixed(text, layer, place)
            else -> {
                val said: PenpotTextChoice = fixed(text, sayer, place = null)
                val isSame: Boolean =
                    sayer.words == layer.words || said.form?.values(layer.words) != null
                when {
                    isSame -> said
                    // Nobody has said it of these words, and an amount or a date is of the app
                    PenpotTextRule.isValue(layer.words) -> Data
                    PenpotTextRule.hasDataInside(layer.words) -> {
                        if (place != null) undecided(place)
                        Data
                    }
                    // Other words are fixed too, and they are another string
                    else -> PenpotTextChoice(isData = text.isChosen, isString = true)
                }
            }
        }
    }

    /** Words with a number or a quote, as `Day 2`, of a copy whose component says other ones. */
    private fun undecided(place: BlueprintPlace): Unit =
        problems.warning(
            place,
            "its component says that it is fixed, and the words of this copy, " +
                "`${place.layer.words.oneLine()}`, have a number or a quote, so the app gives " +
                "them: say that it is data, or choose its string, with what changes in it as data",
        )

    private fun fixed(
        text: BlueprintText.Fixed,
        layer: BlueprintLayer,
        place: BlueprintPlace?,
    ): PenpotTextChoice {
        val template = BlueprintTemplate(layer.words, text.pieces)
        val plural: BlueprintWords? =
            text.key
                .takeIf(String::isNotEmpty)
                ?.let { strings.find(it, layer.file) }
                ?.get(strings.of(layer.file).languages.first())
                ?.takeIf(BlueprintWords::isPlural)
        val form: PenpotStringForm? =
            when {
                plural != null ->
                    PenpotStringForm(
                        one =
                            BlueprintTemplate.form(plural.forms[BlueprintWords.One] ?: plural.main)
                                .trim(),
                        other = BlueprintTemplate.form(plural.main).trim(),
                        numbers = template.numbers,
                    )
                text.pieces.any { it.isData } ->
                    PenpotStringForm(
                        one = null,
                        other = template.form.trim(),
                        numbers = template.numbers,
                    )
                else -> null
            }
        val isKey: Boolean = PenpotStringRules.isKey(text.key)
        if (place != null) {
            check(text, template, plural, place)
            if (text.key.isNotEmpty() && isKey) translations.use(text.key, form, place)
        }
        return PenpotTextChoice(
            // A string that is data too is one of several, and the app chooses it
            isData = text.isChosen,
            isString = true,
            key = text.key.takeIf { isKey }?.let(PenpotStringKeys::normalized),
            form = form,
        )
    }

    private fun check(
        text: BlueprintText.Fixed,
        template: BlueprintTemplate,
        plural: BlueprintWords?,
        place: BlueprintPlace,
    ) {
        val words: String = place.layer.words.oneLine()
        if (text.key.isNotEmpty() && !PenpotStringRules.isKey(text.key)) {
            problems.fault(
                place,
                "`${text.key}` isn't a key of a string for the code: write it in lowercase, with " +
                    "dots or underscores, as `payments.record`",
            )
        }
        template.lost.forEach { piece ->
            problems.fault(
                place,
                "the piece `${piece.name}` is `${piece.words}`, and the text, `$words`, doesn't " +
                    "say it: choose its words again",
            )
        }
        if (plural == null) return
        if (template.numbers.isEmpty()) {
            problems.fault(
                place,
                "the string `${text.key}` changes with a number, and no piece of `$words` says " +
                    "that it is one: choose `number` in the piece with the quantity",
            )
        }
        val others: Set<String> =
            plural.forms.keys - setOf(BlueprintWords.One, BlueprintWords.Other)
        if (others.isNotEmpty()) {
            problems.warning(
                place,
                "the string `${text.key}` has a text for ${others.joinToString(" and ") { "`$it`" }}, " +
                    "and the language of the design only has the ones of `one` and `other` in the code",
            )
        }
    }
}

/** A text that the app gives. */
private val Data: PenpotTextChoice = PenpotTextChoice(isData = true)

/** A number that the app gives. */
private val Number: PenpotTextChoice = PenpotTextChoice(isData = true, isNumber = true)

/** The words of a text cut by its [pieces], each one after the one before it and what it skips. */
internal class BlueprintTemplate(words: String, pieces: List<BlueprintPiece>) {

    /** The pieces that the words don't have. */
    val lost: List<BlueprintPiece>

    /** The names of its data that are numbers, in order. */
    val numbers: List<String> = pieces.filter { it.isNumber }.map { name(it.name) }.distinct()

    /** The text with the names of its data, as `{taken} of {total} seats`. */
    val form: String

    init {
        val missing: MutableList<BlueprintPiece> = mutableListOf()
        var at = 0
        form = buildString {
            for (piece: BlueprintPiece in pieces) {
                val start: Int? =
                    generateSequence(words.indexOf(piece.words, at)) {
                            words.indexOf(piece.words, it + 1)
                        }
                        .takeWhile { it >= 0 }
                        .elementAtOrNull(piece.skips)
                if (start == null) {
                    missing += piece
                    continue
                }
                append(words, at, start)
                append(if (piece.isData) "{${name(piece.name)}}" else piece.words)
                at = start + piece.words.length
            }
            append(words, at, words.length)
        }
        lost = missing
    }

    companion object {
        private val Data: Regex = Regex("""\{(\w+)}""")

        /** Some words with their own look, as `<terms>terms of use</terms>`. */
        private val Look: Regex = Regex("""<(\w+)>(.*?)</\1>""", RegexOption.DOT_MATCHES_ALL)

        /** What a string of Blueprint says, as the generation reads its data, and without looks. */
        fun form(template: String): String =
            Data.replace(withoutLooks(template)) { "{${name(it.groupValues[1])}}" }

        fun hasLooks(template: String): Boolean = Look.containsMatchIn(template)

        private fun withoutLooks(template: String): String {
            // One can be inside another one
            var text: String = template
            while (Look.containsMatchIn(text)) text = Look.replace(text) { it.groupValues[2] }
            return text
        }

        /** The name of a parameter doesn't have `_`: `pickup_point` is `pickup point`. */
        private fun name(name: String): String =
            name.split("_").filter(String::isNotEmpty).joinToString(" ")
    }
}
