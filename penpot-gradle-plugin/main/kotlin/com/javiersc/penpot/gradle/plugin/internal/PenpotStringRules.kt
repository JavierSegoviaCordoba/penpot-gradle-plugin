package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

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
