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

    /** The rule of a text of a tree that [ruled] returns. */
    fun rule(text: JsonObject?): PenpotTextRule =
        text?.double(RuleKey)?.toInt()?.let(rules::get)
            ?: PenpotTextRule(null, inList = false, component = null, sayingMain = null)

    /** The [board] of a screen, or a main, with the rule of each of its texts. */
    fun ruled(board: JsonObject, problem: (String) -> Unit): JsonObject {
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
        val main: PenpotTextChoice? = choice(layer.facts(PenpotFacts.OfMainKey), name, problem)
        val own: PenpotTextChoice? = choice(layer.facts, name, problem)
        return PenpotTextRule(
            choice = own ?: main,
            inList = inList,
            component = component,
            sayingMain = if (own == null && main != null) component else null,
        )
    }

    /** What the [facts] of the text [name] say that it is, without the data that isn't valid. */
    private fun choice(
        facts: PenpotFacts,
        name: String,
        problem: (String) -> Unit,
    ): PenpotTextChoice? {
        val choice: PenpotTextChoice = facts.text ?: return null
        val form: PenpotStringForm = choice.form ?: return choice
        if (form.isValid) return choice
        problem(
            if (form.one == null)
                "`$name` has `${form.other}`, whose data isn't valid: name each part, as " +
                    "`{taken}`, with a text between them"
            else
                "`$name` has `${form.one} | ${form.other}`, whose quantity isn't valid: name it, " +
                    "as `{count} seat | {count} seats`"
        )
        return choice.copy(form = null)
    }

    companion object {
        /** The key of a text with its rule, in memory only. */
        private const val RuleKey: String = "textRule"

        /** What the name of a list ends with, as `rows[]`. */
        private const val ListSuffix: String = "[]"

        private val Key: Regex = Regex("""[a-z][a-z0-9]*([._-][a-z0-9]+)*""")

        /** If a [key] can be the one of a string, as `payments.record`. */
        fun isKey(key: String): Boolean = Key.matches(key)
    }
}
