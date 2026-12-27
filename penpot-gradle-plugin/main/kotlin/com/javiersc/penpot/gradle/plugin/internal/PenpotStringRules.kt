package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Says of each text of a screen if it is a string or data, from what Penpot Blueprint says of it.
 * What the screen says goes before what its component does. [PenpotTextRule.source] says what the
 * texts that nobody has said are.
 */
internal class PenpotStringRules {

    private val rules: MutableList<PenpotTextRule> = mutableListOf()

    /** The rule of a text of a tree that [marked] returns. */
    fun rule(text: JsonObject?): PenpotTextRule =
        text?.double(RuleKey)?.toInt()?.let(rules::get)
            ?: PenpotTextRule(null, inList = false, component = null, markedMain = null)

    /** The [board] of a screen, or a main, with the rule of each of its texts. */
    fun marked(board: JsonObject, problem: (String) -> Unit): JsonObject {
        fun visit(layer: JsonObject, inList: Boolean, component: String?): JsonObject {
            val name: String = layer.string("name").orEmpty()
            if (layer.string("type") == "text") {
                rules += ofText(layer, name, inList, component, problem)
                return JsonObject(layer + (RuleKey to JsonPrimitive(rules.lastIndex)))
            }
            val children: List<JsonObject> = layer.objects("children")
            if (children.isEmpty()) return layer
            val own: String? = layer.child("copy")?.string("component") ?: component
            val isList: Boolean = inList || name.endsWith(ListSuffix)
            return JsonObject(
                layer + ("children" to JsonArray(children.map { visit(it, isList, own) }))
            )
        }
        return visit(board, inList = false, component = null)
    }

    /** What is said of a text, in its screen or in the main of its [component]. */
    private fun ofText(
        layer: JsonObject,
        name: String,
        inList: Boolean,
        component: String?,
        problem: (String) -> Unit,
    ): PenpotTextRule {
        val main: PenpotTextChoice? =
            choice(layer.strings(MainMarksKey), name, component != null, problem)
        val own: PenpotTextChoice? =
            choice(layer.strings("marks"), name, component != null, problem)
        return PenpotTextRule(
            choice = own ?: main,
            inList = inList,
            component = component,
            markedMain = if (own == null && main != null) component else null,
        )
    }

    private fun choice(
        written: List<String>,
        name: String,
        isInCopy: Boolean,
        problem: (String) -> Unit,
    ): PenpotTextChoice? {
        val marks: PenpotMarks = PenpotMarks.ofText(written)
        if (isInCopy) marks.errors.forEach { problem("`$name`: $it") }
        var choice = PenpotTextChoice(isData = marks.isData, isString = false)
        marks.strings.forEach { choice = choice.with(it, "`$name`", problem) }
        marks.plurals.forEach { choice = choice.withPlural(it, "`$name`", problem) }
        return choice.takeIf { it.isData || it.isString }
    }

    /** The choice with the [value] of an `@string`: a key, or a text with its data. */
    private fun PenpotTextChoice.with(
        value: String?,
        where: String,
        problem: (String) -> Unit,
    ): PenpotTextChoice {
        if (value == null) return copy(isString = true)
        val mark: String = PenpotMarks.said(PenpotMarks.Text, value)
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
            problem(
                "$where has `$mark`, which isn't a key: write it in lowercase, as `payments.record`"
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
                "$where has `${PenpotMarks.said(PenpotMarks.Plural, value)}`, whose quantity isn't valid: name it, as `{count} seat | {count} seats`"
            )
        }
        return copy(isString = true, form = form ?: this.form)
    }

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
