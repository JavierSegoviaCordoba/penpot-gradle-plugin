package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotStringForm
import com.javiersc.penpot.gradle.plugin.internal.PenpotStringRules
import com.javiersc.penpot.gradle.plugin.internal.PenpotTextRule

/**
 * The marks that say the same as what Blueprint says of a text: a string, with its data, or data.
 */
internal class BlueprintTextMarks(
    private val reader: BlueprintReader,
    private val strings: BlueprintStringsReader,
    private val translations: BlueprintTranslations,
    private val problems: BlueprintProblems,
) {

    /** What the text of [place] is, or null if nobody has said it. */
    fun of(place: BlueprintPlace): List<BlueprintMark>? = of(place.layer, place)

    /** What the layer that the one of [place] copies is, or null if nobody has said it. */
    fun ofOrigin(place: BlueprintPlace): List<BlueprintMark>? =
        reader.origin(place.layer)?.let { of(it, place = null) }

    /** The problems are told where they are said, in [place], and not in each copy. */
    private fun of(layer: BlueprintLayer, place: BlueprintPlace?): List<BlueprintMark>? {
        val seen: BlueprintSeen = reader.see(layer)
        val text: BlueprintText = seen.find<BlueprintText>() ?: return null
        val sayer: BlueprintLayer = seen.sayers.getValue(BlueprintKey.Text)
        return when {
            text is BlueprintText.Data -> listOf(BlueprintMark(PenpotMarks.Data))
            text !is BlueprintText.Fixed -> null
            sayer === layer -> fixed(text, layer, place).marks
            else -> {
                val said: Said = fixed(text, sayer, place = null)
                val isSame: Boolean =
                    sayer.words == layer.words || said.form?.values(layer.words) != null
                when {
                    isSame -> said.marks
                    // Nobody has said it of these words, and an amount or a date is of the app
                    PenpotTextRule.isValue(layer.words) -> listOf(BlueprintMark(PenpotMarks.Data))
                    PenpotTextRule.hasDataInside(layer.words) -> {
                        if (place != null) undecided(place)
                        listOf(BlueprintMark(PenpotMarks.Data))
                    }
                    // Another one of the strings that the app chooses
                    text.isChosen -> Chosen
                    // Other words are fixed too, and they are another string
                    else -> listOf(BlueprintMark(PenpotMarks.Text))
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

    private class Said(val marks: List<BlueprintMark>, val form: PenpotStringForm?)

    private fun fixed(
        text: BlueprintText.Fixed,
        layer: BlueprintLayer,
        place: BlueprintPlace?,
    ): Said {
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
                            BlueprintTemplate.form(plural.forms[BlueprintWords.One] ?: plural.main),
                        other = BlueprintTemplate.form(plural.main),
                    )
                text.pieces.any { it.isData } -> PenpotStringForm(one = null, template.form.trim())
                else -> null
            }
        val isKey: Boolean = PenpotStringRules.isKey(text.key)
        if (place != null) {
            check(text, template, plural, place)
            if (text.key.isNotEmpty() && isKey) translations.use(text.key, form, place)
        }
        val marks: List<BlueprintMark> =
            listOfNotNull(
                    // With both marks, the app chooses one of the strings
                    BlueprintMark(PenpotMarks.Data).takeIf {
                        text.isChosen && (isKey || form != null)
                    },
                    text.key.takeIf { isKey }?.let { BlueprintMark(PenpotMarks.Text, it) },
                    form?.let {
                        if (it.one == null) BlueprintMark(PenpotMarks.Text, it.other)
                        else BlueprintMark(PenpotMarks.Plural, "${it.one} | ${it.other}")
                    },
                )
                .ifEmpty { if (text.isChosen) Chosen else listOf(BlueprintMark(PenpotMarks.Text)) }
        return Said(marks, form)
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
        if (plural.forms.values.any { "|" in it }) {
            problems.fault(
                place,
                "the string `${text.key}` changes with a number, so it can't have `|`",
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

/** The marks of a text that is one of several strings, and the app says which one. */
private val Chosen: List<BlueprintMark> =
    listOf(BlueprintMark(PenpotMarks.Data), BlueprintMark(PenpotMarks.Text))

/** The words of a text cut by its [pieces], each one after the one before it. */
internal class BlueprintTemplate(words: String, pieces: List<BlueprintPiece>) {

    /** The pieces that the words don't have. */
    val lost: List<BlueprintPiece>

    /** The text with the names of its data, as `{taken} of {total} seats`. */
    val form: String

    init {
        val missing: MutableList<BlueprintPiece> = mutableListOf()
        var at = 0
        form = buildString {
            for (piece: BlueprintPiece in pieces) {
                val start: Int = words.indexOf(piece.words, at)
                if (start < 0) {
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
