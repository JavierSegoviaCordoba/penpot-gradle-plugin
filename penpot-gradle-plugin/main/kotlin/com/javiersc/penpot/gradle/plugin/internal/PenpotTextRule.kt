package com.javiersc.penpot.gradle.plugin.internal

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

/** What the component does with a text, which says if it is data when no mark does. */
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
 * between braces. With a quantity it has a text for [one] and another one for the [other] ones.
 */
internal data class PenpotStringForm(val one: String?, val other: String) {

    /** The names of its data, in order, as `taken` and `total`. */
    val names: List<String> =
        listOfNotNull(other, one)
            .flatMap { form -> Placeholder.findAll(form).map { it.groupValues[1].trim() } }
            .distinct()

    /** The number that says which of its texts is drawn, with a quantity. */
    val quantity: String?
        get() = if (one == null) null else names.firstOrNull()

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

    /** The texts for the resources, with `%1$d` for the data that is [numbers], and `%1$s`. */
    fun formatted(numbers: Set<String>): Pair<String?, String> {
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

        fun isForm(text: String): Boolean = Placeholder.containsMatchIn(text)

        /** The text of `@string`, or null if the name of a part of it isn't valid. */
        fun of(text: String): PenpotStringForm? = PenpotStringForm(null, text.trim()).valid()

        /** The texts of `@plural`, or null if they aren't valid. */
        fun ofPlural(value: String): PenpotStringForm? {
            val forms: List<String> = value.split("|").map(String::trim)
            if (forms.size != 2) return null
            return PenpotStringForm(one = forms[0], other = forms[1]).valid()
        }

        private fun PenpotStringForm.valid(): PenpotStringForm? = takeIf {
            names.isNotEmpty() && names.all(Name::matches) && !hasTogether(other)
        }

        /** Two parts without a text between them can't be told apart in the design. */
        private fun hasTogether(form: String): Boolean = "}{" in form.replace(" ", "")
    }
}

/** What the marks around a text say that it is. */
internal data class PenpotTextChoice(
    val isData: Boolean = false,
    val isString: Boolean = false,
    /** The key that it has in the strings, as `payments_record`. */
    val key: String? = null,
    val form: PenpotStringForm? = null,
)

/** What a text is: the nearest mark that says it, and where the text is. */
internal class PenpotTextRule(
    private val choice: PenpotTextChoice?,
    /** The mark is of this text, and not of all the ones of its copy or its board. */
    private val isNamed: Boolean,
    /** It is in the items of a list. */
    val inList: Boolean,
    /** The component whose copy has the text, null for a text of the screen. */
    val component: String?,
    /** The component whose main has the mark, null if the screen has it. */
    val markedMain: String?,
) {
    val isMarked: Boolean = choice != null

    /** The app chooses it among several strings, as the label of a status. */
    val isChosen: Boolean = choice?.isData == true && choice.isString

    /** The key that its mark gives it. */
    val key: String? = choice?.key

    /** The data inside it that its mark says. */
    val form: PenpotStringForm? = choice?.form

    /** The rule without the mark, for a text that isn't as the one of the mark of its main. */
    fun withoutMark(): PenpotTextRule = PenpotTextRule(null, false, inList, component, null)

    /** If a text is data only because it is in a list, whose items can be fixed options. */
    fun isUnmarkedOfList(text: String, role: PenpotTextRole): Boolean =
        !isMarked && inList && role == PenpotTextRole.Text && !isValue(text)

    fun source(text: String, role: PenpotTextRole): PenpotTextSource {
        val hasWords: Boolean = text.any(Char::isLetter)
        val isData: Boolean = choice?.isData == true
        val isOption: Boolean = isData && choice?.isString == true
        return when {
            choice != null && isNamed ->
                when {
                    isOption -> PenpotTextSource.Option
                    isData -> PenpotTextSource.Data
                    role == PenpotTextRole.Field || role == PenpotTextRole.Error ->
                        PenpotTextSource.Option
                    else -> PenpotTextSource.Fixed
                }
            role == PenpotTextRole.Field -> PenpotTextSource.Data
            role == PenpotTextRole.Placeholder ->
                if (hasWords && (!isData || isOption)) PenpotTextSource.Fixed
                else PenpotTextSource.Data
            role == PenpotTextRole.Error ->
                if (hasWords && (!isData || isOption)) PenpotTextSource.Option
                else PenpotTextSource.Data
            isValue(text) -> PenpotTextSource.Data
            isData && !isOption -> PenpotTextSource.Data
            choice == null && inList -> PenpotTextSource.Data
            // A mark of a whole component or board doesn't say what the number of a text is
            hasDataInside(text) -> PenpotTextSource.Undecided
            isOption -> PenpotTextSource.Option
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
