package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonElement

/** What a layer, a component or a board of a test says, as the property of its JSON. */
internal fun says(vararg facts: PenpotFact): String = says(PenpotFacts.Key, facts.toList())

internal fun says(facts: PenpotFacts): String = says(PenpotFacts.Key, facts.all)

/** What the component of a text of a test says of it, as the property of its JSON. */
internal fun mainSays(vararg facts: PenpotFact): String =
    says(PenpotFacts.OfMainKey, facts.toList())

private fun says(key: String, facts: List<PenpotFact>): String {
    val json: JsonElement? = PenpotFacts(facts).json()
    return "\"$key\": ${json ?: "[]"}"
}

/** The facts of the texts, which are the same ones in all the tests. */
internal object TextFacts {

    /** It is data of the app. */
    val Data: PenpotFact = PenpotFact.Text(PenpotTextChoice(isData = true))

    /** It is a string of the design. */
    val Fixed: PenpotFact = PenpotFact.Text(PenpotTextChoice(isString = true))

    /** The app chooses it among the strings of the design. */
    val Chosen: PenpotFact = PenpotFact.Text(PenpotTextChoice(isData = true, isString = true))

    fun key(key: String, isChosen: Boolean = false): PenpotFact =
        PenpotFact.Text(PenpotTextChoice(isData = isChosen, isString = true, key = key))

    /** It is a number that the app gives. */
    val Number: PenpotFact = PenpotFact.Text(PenpotTextChoice(isData = true, isNumber = true))

    /** It has data inside, as `{taken} seats`, some of it [numbers], and another text for [one]. */
    fun form(
        other: String,
        one: String? = null,
        key: String? = null,
        numbers: List<String> = emptyList(),
    ): PenpotFact =
        PenpotFact.Text(
            PenpotTextChoice(
                isString = true,
                key = key,
                form = PenpotStringForm(one, other, numbers),
            )
        )
}
