package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.Serializable

/** What a text of a screen is for the strings of the resources. */
internal enum class PenpotTextSource {
    /** A fixed text, which the screen takes from the strings. */
    Fixed,
    /** Data, which the app gives, so it is a parameter of the screen. */
    Data,
    /** A string that the app chooses, as a status: it is in the strings, and a parameter. */
    Option,
    /**
     * Words with a number, as `Step 2 of 4`, or with something between quotes, as `Delete
     * “Lisbon”`, which can be both: it is a parameter, and it is reported.
     */
    Undecided,
}

/** What the component does with a text, which says if it is data when nobody does. */
internal enum class PenpotTextRole {
    Text,
    /** What is written in a field, which is always of the app. */
    Field,
    /** The example of an empty field. */
    Placeholder,
    /** The message of the error of a field, which the app chooses. */
    Error,
}

/**
 * The text of a string with data inside, as `{taken} of {total} seats`: the names of its data are
 * between braces. With a quantity it has a text for [one] and another one for the [other] ones. The
 * data that is one of the [numbers] is an `Int`, and the first of them is the quantity.
 */
@Serializable
internal data class PenpotStringForm(
    val one: String?,
    val other: String,
    val numbers: List<String> = emptyList(),
) {

    /** The names of its data, in order, as `taken` and `total`. */
    val names: List<String> =
        listOfNotNull(other, one)
            .flatMap { form -> Placeholder.findAll(form).map { it.groupValues[1].trim() } }
            .distinct()

    /** The number that says which of its texts is drawn, with a quantity. */
    val quantity: String?
        get() = if (one == null) null else numbers.firstOrNull()

    /** If each part of it has a name that the code can have, and a text next to it. */
    val isValid: Boolean
        get() = names.isNotEmpty() && names.all(Name::matches) && !hasTogether(other)

    /** The data of a [text] of the design, by name, or null if it isn't as this one. */
    fun values(text: String): Map<String, String>? {
        val drawn: String = text.trim()
        values(other, drawn)?.let {
            return it
        }
        if (one == null) return null
        return values(one, drawn)?.let { values -> names.associateWith { values[it] ?: "1" } }
    }

    private fun values(form: String, text: String): Map<String, String>? {
        val names: List<String> =
            Placeholder.findAll(form).map { it.groupValues[1].trim() }.toList()
        val fixed: List<String> = form.split(Placeholder).map(Regex::escape)
        val match: MatchResult =
            Regex(fixed.joinToString("(.+?)"), RegexOption.DOT_MATCHES_ALL).matchEntire(text)
                ?: return null
        return names.zip(match.groupValues.drop(1)).toMap()
    }

    /** The texts for the resources, with `%1$d` for the [numbers], and `%1$s` for the words. */
    fun formatted(): Pair<String?, String> {
        fun format(form: String): String =
            Placeholder.replace(form) { match ->
                val name: String = match.groupValues[1].trim()
                "%${names.indexOf(name) + 1}$${if (name in numbers) "d" else "s"}"
            }
        return one?.let(::format) to format(other)
    }

    companion object {
        private val Placeholder: Regex = Regex("""\{([^{}]*)}""")

        /** A name of a parameter, as `taken`. */
        private val Name: Regex = Regex("""[a-zA-Z][a-zA-Z0-9]*(?:[ -][a-zA-Z0-9]+)*""")

        /** Two parts without a text between them can't be told apart in the design. */
        private fun hasTogether(form: String): Boolean = "}{" in form.replace(" ", "")
    }
}

/** What the design says that a text is. */
@Serializable
internal data class PenpotTextChoice(
    val isData: Boolean = false,
    val isString: Boolean = false,
    /** The key that it has in the strings, as `payments_record`. */
    val key: String? = null,
    val form: PenpotStringForm? = null,
    /** It is data that is a number, and not words. */
    val isNumber: Boolean = false,
) {
    /** What it is called in Penpot Blueprint, for the messages. */
    val said: String
        get() =
            when {
                isNumber -> "text: data, a number"
                isData && !isString -> "text: data"
                key != null -> "text.key: $key"
                form != null -> "text: ${listOfNotNull(form.one, form.other).joinToString(" | ")}"
                else -> "text: fixed"
            }
}

/** What a text is: what the design says of it, and where the text is. */
internal class PenpotTextRule(
    private val choice: PenpotTextChoice?,
    /** It is in the items of a list. */
    val inList: Boolean,
    /** The component whose copy has the text, null for a text of the screen. */
    val component: String?,
    /** The component that says it, null if the screen does. */
    val sayingMain: String?,
) {
    val isSaid: Boolean = choice != null

    /** The app chooses it among several strings, as the label of a status. */
    val isChosen: Boolean = choice?.isData == true && choice.isString

    /** The app gives a number, and not words. */
    val isNumber: Boolean = choice?.isNumber == true

    /** The key that the design gives it. */
    val key: String? = choice?.key

    /** The data inside it that the design says. */
    val form: PenpotStringForm? = choice?.form

    /** The rule of a text that isn't as the one of its component, which says it of its own. */
    fun unsaid(): PenpotTextRule = PenpotTextRule(null, inList, component, null)

    /** If a text is data only because it is in a list, whose items can be fixed options. */
    fun isUnsaidOfList(text: String, role: PenpotTextRole): Boolean =
        !isSaid && inList && role == PenpotTextRole.Text && !isValue(text)

    fun source(text: String, role: PenpotTextRole): PenpotTextSource {
        val hasWords: Boolean = text.any(Char::isLetter)
        return when {
            choice != null ->
                when {
                    isChosen -> PenpotTextSource.Option
                    choice.isData -> PenpotTextSource.Data
                    role == PenpotTextRole.Field || role == PenpotTextRole.Error ->
                        PenpotTextSource.Option
                    else -> PenpotTextSource.Fixed
                }
            role == PenpotTextRole.Field || isValue(text) && role == PenpotTextRole.Text ->
                PenpotTextSource.Data
            role == PenpotTextRole.Placeholder ->
                if (hasWords) PenpotTextSource.Fixed else PenpotTextSource.Data
            role == PenpotTextRole.Error ->
                if (hasWords) PenpotTextSource.Option else PenpotTextSource.Data
            inList -> PenpotTextSource.Data
            hasDataInside(text) -> PenpotTextSource.Undecided
            else -> PenpotTextSource.Fixed
        }
    }

    companion object {

        /** If a text is data as it is written, as an amount, a date or an email. */
        fun isValue(text: String): Boolean =
            text.none(Char::isLetter) ||
                PenpotTextLines.isValue(text) ||
                Address.matches(text) ||
                Date.matches(text.trim())

        /** If the words of a text have a number or a quote, which are data or part of them. */
        fun hasDataInside(text: String): Boolean =
            text.any(Char::isDigit) || Quoted.containsMatchIn(text)

        /** A whole text that is an email or an address of the web. */
        private val Address: Regex = Regex("""[\w.+-]+@[\w-]+(\.[\w-]+)+|(https?://|www\.)\S+""")

        /**
         * A whole text that is a date or an hour, as `Thursday, 1 January 2026` or `Fri 10 Jul at 9
         * am`: names of days and months and a number.
         */
        private val Date: Regex =
            listOf(
                    "jan(uary)?|feb(ruary)?|mar(ch)?|apr(il)?|may|june?|july?|aug(ust)?|sept?(ember)?",
                    "oct(ober)?|nov(ember)?|dec(ember)?",
                    "mon(day)?|tue(s(day)?)?|wed(nesday)?|thu(rs(day)?)?|fri(day)?|sat(urday)?|sun(day)?",
                    "at|to|of|am|pm",
                )
                .joinToString("|")
                .let {
                    Regex(
                        """(?=.*\d)((\b($it)\b|\d+(st|nd|rd|th|am|pm|h)?)[^\p{L}\d]*)+""",
                        RegexOption.IGNORE_CASE,
                    )
                }

        /** What is between quotes in a text, as a name, which is usually data. */
        private val Quoted: Regex = Regex("""“[^”]+”|«[^»]+»|"[^"]+"|„[^“”]+[“”]""")
    }
}
