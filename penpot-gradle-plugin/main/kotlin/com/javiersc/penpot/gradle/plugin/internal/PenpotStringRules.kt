package com.javiersc.penpot.gradle.plugin.internal

import java.text.Normalizer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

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

/**
 * Says of each text of a screen if it is a string or data, from the marks `@data`, `@string` and
 * `@plural`. The nearest one to the text wins, first the ones of the screen, in the name of the
 * text, of its copy and of the boards around it, and then the ones of the mains, in the names of
 * their texts and copies and in their annotations. [PenpotTextRule.source] says what the texts
 * without marks are.
 */
internal class PenpotStringRules(
    /** The mains of the components, with their variants, by name. */
    private val mains: Map<String, List<JsonObject>>,
    private val customMarks: Set<String>,
) {
    private val rules: MutableList<PenpotTextRule> = mutableListOf()

    /** The names of the texts of each component. */
    private val mainTexts: Map<String, Set<String>> by lazy {
        mains.mapValues { (_, variants) -> variants.flatMap(::texts).toSet() }
    }

    /** What the marks of a layer say: of all of its texts, and of some of them by name. */
    private class Marked(
        val isInScreen: Boolean,
        val component: String?,
        val all: PenpotTextChoice?,
        val named: Map<String, PenpotTextChoice>,
    )

    /** The rule of a text of a tree that [marked] returns. */
    fun rule(text: JsonObject?): PenpotTextRule =
        text?.double(RuleKey)?.toInt()?.let(rules::get)
            ?: PenpotTextRule(null, isNamed = false, inList = false, component = null, null)

    /** The [board] of a screen, or a main, with the rule of each of its texts. */
    fun marked(board: JsonObject, isMain: Boolean, problem: (String) -> Unit): JsonObject {
        fun visit(
            layer: JsonObject,
            around: List<Marked>,
            inList: Boolean,
            component: String?,
        ): JsonObject {
            val name: String = layer.string("name").orEmpty()
            val isInCopy: Boolean = component != null || isMain
            val copy: JsonObject? = layer.child("copy")
            val here: MutableList<Marked> = around.toMutableList()
            if (layer.string("type") == "text") {
                here += textMarks(layer, name, component, problem)
                rules += rule(name, here, inList, component)
                return JsonObject(layer + (RuleKey to JsonPrimitive(rules.lastIndex)))
            }
            val own: String? = copy?.string("component") ?: component
            if (copy != null) {
                here += annotated(own.orEmpty(), copy, problem)
                here +=
                    choices(
                        PenpotMarks.ofCopy(layer.strings("marks"), customMarks),
                        "`$name`",
                        texts(layer).toSet(),
                        mainTexts[own].orEmpty(),
                        isInScreen = !isInCopy,
                        component = if (isInCopy) component else null,
                        problem,
                    )
            } else if (!isInCopy) {
                val marks: PenpotMarks = PenpotMarks.ofBoard(layer.strings("marks"))
                val all = PenpotTextChoice(marks.data.isNotEmpty(), marks.strings.isNotEmpty())
                if (all.isData || all.isString) {
                    here += Marked(isInScreen = true, component = null, all, emptyMap())
                }
            }
            val children: List<JsonObject> = layer.objects("children")
            if (children.isEmpty()) return layer
            val isList: Boolean = inList || name.endsWith(ListSuffix)
            val marked: List<JsonObject> = children.map { visit(it, here, isList, own) }
            return JsonObject(layer + ("children" to JsonArray(marked)))
        }
        return visit(board, emptyList(), inList = false, component = null)
    }

    private fun rule(
        name: String,
        around: List<Marked>,
        inList: Boolean,
        component: String?,
    ): PenpotTextRule {
        val (screen: List<Marked>, main: List<Marked>) = around.partition { it.isInScreen }
        for (marked: Marked in screen.reversed() + main.reversed()) {
            val named: PenpotTextChoice? = marked.named[name]
            val choice: PenpotTextChoice = named ?: marked.all ?: continue
            return PenpotTextRule(
                choice = choice,
                isNamed = named != null,
                inList = inList,
                component = component,
                markedMain = marked.component,
            )
        }
        return PenpotTextRule(null, isNamed = false, inList, component, markedMain = null)
    }

    /** What the marks in the name of a text say, the ones of its copy and the ones of its main. */
    private fun textMarks(
        layer: JsonObject,
        name: String,
        component: String?,
        problem: (String) -> Unit,
    ): List<Marked> =
        listOf(MainMarksKey to component, "marks" to null).mapNotNull { (key, main) ->
            val marks: PenpotMarks = PenpotMarks.ofText(layer.strings(key))
            if (component != null) marks.errors.forEach { problem("`$name`: $it") }
            var choice = PenpotTextChoice(isData = marks.data.isNotEmpty(), isString = false)
            marks.strings.forEach { choice = choice.with(it, marks.place, "`$name`", problem) }
            marks.plurals.forEach { choice = choice.withPlural(it, "`$name`", problem) }
            if (!choice.isData && !choice.isString) null
            else Marked(key != MainMarksKey, main, all = null, mapOf(name to choice))
        }

    private val annotations: MutableMap<String, Marked?> = mutableMapOf()

    /** What the annotation of the main of a [copy] says of its texts. */
    private fun annotated(
        component: String,
        copy: JsonObject,
        problem: (String) -> Unit,
    ): List<Marked> {
        val annotation: String = copy.string("annotation") ?: return emptyList()
        return listOfNotNull(
            annotations.getOrPut("$component\n$annotation") {
                val texts: Set<String> = mainTexts[component].orEmpty()
                choices(
                        PenpotMarks(annotation, customMarks),
                        "the annotation of `$component`",
                        texts,
                        texts,
                        isInScreen = false,
                        component = component,
                        problem,
                    )
                    .singleOrNull()
            }
        )
    }

    /** What the marks of a copy or of a main say of its texts. */
    private fun choices(
        marks: PenpotMarks,
        where: String,
        /** The texts that it has, whose only one takes a mark that doesn't say which one. */
        drawn: Set<String>,
        /** The texts of all the variants of its component. */
        known: Set<String>,
        isInScreen: Boolean,
        component: String?,
        problem: (String) -> Unit,
    ): List<Marked> {
        if (marks.data.isEmpty() && marks.strings.isEmpty() && marks.plurals.isEmpty()) {
            return emptyList()
        }
        val texts: Set<String> = drawn + known
        var all = PenpotTextChoice()
        val named: MutableMap<String, PenpotTextChoice> = mutableMapOf()
        fun change(name: String, choice: (PenpotTextChoice) -> PenpotTextChoice) {
            named[name] = choice(named[name] ?: PenpotTextChoice())
        }
        /** The names of a [value], as `title, meta`, or null if one isn't a text. */
        fun names(value: String): List<String>? =
            value.split(",").map(String::trim).takeIf { names -> names.all { it in texts } }
        fun unknown(mark: String) {
            val options: String = texts.sorted().joinToString { "`$it`" }
            problem("$where has `$mark`, but it has no text with that name: its texts are $options")
        }
        /** The text that a [value] is of, as `title` in `title = payments.record`, and the rest. */
        fun target(value: String, mark: String): Pair<String, String>? {
            val layer: String = value.substringBefore("=", missingDelimiterValue = "").trim()
            if (layer in texts && layer.isNotEmpty()) {
                return layer to value.substringAfter("=").trim()
            }
            if (layer.isNotEmpty() && !PenpotStringForm.isForm(layer)) {
                unknown(mark)
                return null
            }
            val only: String? = drawn.singleOrNull()
            if (only == null) {
                problem(
                    "$where has `$mark`, but it has ${drawn.size} texts: write which one, as `${PenpotMarks.mark(PenpotMarks.Text, "${drawn.sorted().firstOrNull() ?: "title"} = $value")}`"
                )
            }
            return only?.let { it to value }
        }
        marks.data.forEach { value ->
            if (value == null) all = all.copy(isData = true)
            else
                names(value)?.forEach { name -> change(name) { it.copy(isData = true) } }
                    ?: unknown(PenpotMarks.mark(PenpotMarks.Data, value))
        }
        marks.strings.forEach { value ->
            val names: List<String>? = value?.let(::names)
            when {
                value == null -> all = all.copy(isString = true)
                names != null -> names.forEach { name -> change(name) { it.copy(isString = true) } }
                else ->
                    target(value, PenpotMarks.mark(PenpotMarks.Text, value))?.let { (name, rest) ->
                        change(name) { it.with(rest, marks.place, where, problem) }
                    }
            }
        }
        marks.plurals.forEach { value ->
            target(value, PenpotMarks.mark(PenpotMarks.Plural, value))?.let { (name, rest) ->
                change(name) { it.withPlural(rest, where, problem) }
            }
        }
        val isAll: Boolean = all.isData || all.isString
        return listOf(Marked(isInScreen, component, all.takeIf { isAll }, named))
    }

    /** The choice with the [value] of an `@string`: a key, or a text with its data. */
    private fun PenpotTextChoice.with(
        value: String?,
        place: PenpotMarks.Place,
        where: String,
        problem: (String) -> Unit,
    ): PenpotTextChoice {
        if (value == null) return copy(isString = true)
        val mark: String = PenpotMarks.mark(PenpotMarks.Text, value)
        if (PenpotStringForm.isForm(value)) {
            val form: PenpotStringForm? = PenpotStringForm.of(value)
            if (form == null) {
                problem(
                    "$where has `$mark`, whose data isn't valid: name each part, as `{taken}`, with a text between them"
                )
            }
            return copy(isString = true, form = form ?: this.form)
        }
        if (!Key.matches(value)) {
            val which: String =
                if (place == PenpotMarks.Place.Text) "" else ", or name the texts of the mark"
            problem(
                "$where has `$mark`, which isn't a key: write it in lowercase, as `payments.record`$which"
            )
            return copy(isString = true)
        }
        return copy(isString = true, key = PenpotStringKeys.normalized(value))
    }

    private fun PenpotTextChoice.withPlural(
        value: String,
        where: String,
        problem: (String) -> Unit,
    ): PenpotTextChoice {
        val form: PenpotStringForm? = PenpotStringForm.ofPlural(value)
        if (form == null) {
            problem(
                "$where has `${PenpotMarks.mark(PenpotMarks.Plural, value)}`, whose quantity isn't valid: name it, as `{count} seat | {count} seats`"
            )
        }
        return copy(isString = true, form = form ?: this.form)
    }

    private fun texts(layer: JsonObject): List<String> =
        listOfNotNull(layer.string("name").takeIf { layer.string("type") == "text" }) +
            layer.objects("children").flatMap(::texts)

    companion object {
        /** The key of a text of the screens file with the marks of its name in its main. */
        const val MainMarksKey: String = "mainMarks"

        /** The key of a text with its rule, in memory only. */
        private const val RuleKey: String = "textRule"

        /** What the name of a list ends with, as `rows[]`. */
        private const val ListSuffix: String = "[]"

        private val Key: Regex = Regex("""[a-z][a-z0-9]*([._-][a-z0-9]+)*""")

        /** If a [key] can be the one of a string, as `payments.record`. */
        fun isKey(key: String): Boolean = Key.matches(key)
    }
}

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
