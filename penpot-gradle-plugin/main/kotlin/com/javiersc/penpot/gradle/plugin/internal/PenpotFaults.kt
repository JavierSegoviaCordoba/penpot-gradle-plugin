package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintDesign
import java.text.Normalizer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A fault of the design in `faults.json`, which `penpotAnalyze` leaves for the other tasks. */
internal data class PenpotFault(
    /** Its fixed name, which is the same in the next analysis, as `button-primary-color`. */
    val id: String,
    /** The name of its Penpot file, empty if the fault isn't of one, as in a translation. */
    val file: String,
    /** The layers down to the one with the fault, as `Button / Primary > label`. */
    val layer: String,
    val problem: String,
    /** What `penpotApply` does, null if a person has to fix it. */
    val fix: String? = null,
    /** If a person decides whether the [fix] is right, so it is only written by its name. */
    val asks: Boolean = false,
    /** If it is only a warning, as in a screen under construction. */
    val isWarning: Boolean = false,
    /** Why the [fix] can't be written, null if it can. */
    val why: String? = null,
    /** The pictures of the board before and after the fix, by theme. */
    val before: Map<String, String> = emptyMap(),
    val after: Map<String, String> = emptyMap(),
) {

    /** If `penpotApply` can write its fix. */
    val hasFix: Boolean
        get() = fix != null && why == null

    val json: JsonObject
        get() =
            JsonObject(
                mapOf(
                    "id" to JsonPrimitive(id),
                    "file" to JsonPrimitive(file),
                    "layer" to JsonPrimitive(layer),
                    "problem" to JsonPrimitive(problem),
                    "fix" to JsonPrimitive(fix),
                    "ask" to JsonPrimitive(asks),
                    "warning" to JsonPrimitive(isWarning),
                    "why" to JsonPrimitive(why),
                    "before" to pictures(before),
                    "after" to pictures(after),
                )
            )

    companion object {

        /** The faults of a `faults.json`, the one of `penpot-cli` or the one of `penpotAnalyze`. */
        fun read(text: String): List<PenpotFault> =
            Json.parseToJsonElement(text)
                .asArray("the faults of the design")
                .filterIsInstance<JsonObject>()
                .map { fault ->
                    PenpotFault(
                        id = fault.string("id").orEmpty(),
                        file = fault.string("file").orEmpty(),
                        layer = fault.string("layer").orEmpty(),
                        problem = fault.string("problem").orEmpty(),
                        fix = fault.string("fix"),
                        asks = fault.flag("ask") == true,
                        isWarning = fault.flag("warning") == true,
                        why = fault.string("why"),
                        before = pictures(fault["before"]),
                        after = pictures(fault["after"]),
                    )
                }

        /** One for each theme, or only one. */
        private fun pictures(element: JsonElement?): Map<String, String> =
            when (element) {
                is JsonObject -> element.keys.associateWith { element.string(it).orEmpty() }
                is JsonPrimitive ->
                    if (element is JsonNull) emptyMap() else mapOf("" to element.content)
                else -> emptyMap()
            }

        private fun pictures(pictures: Map<String, String>): JsonObject =
            JsonObject(pictures.mapValues { JsonPrimitive(it.value) })

        fun write(faults: List<PenpotFault>): String =
            JsonArray(faults.map(PenpotFault::json)).toString()

        /** The [faults] with other names in the ones that have the same. */
        fun named(faults: List<PenpotFault>): List<PenpotFault> {
            val used: MutableSet<String> = mutableSetOf()
            return faults.map { fault ->
                val id: String =
                    generateSequence(1) { it + 1 }
                        .map { if (it == 1) fault.id else "${fault.id}-$it" }
                        .first(used::add)
                fault.copy(id = id)
            }
        }

        /** A name in lower case with hyphens, as `button-primary-color`. */
        fun id(vararg parts: String): String =
            parts
                .joinToString("-") { part ->
                    Normalizer.normalize(part, Normalizer.Form.NFD)
                        .replace(Regex("\\p{M}+"), "")
                        .lowercase()
                        .replace(Regex("[^a-z0-9]+"), "-")
                        .trim('-')
                }
                .replace(Regex("-{2,}"), "-")
                .trim('-')
    }
}

/** The faults that the rules of the generator find, whose components are in the file [library]. */
internal fun PenpotCheckedDesign.asFaults(library: String): List<PenpotFault> =
    faults.map { fault ->
        val file: String =
            boards
                .firstOrNull { it.name == fault.owner || it.name.startsWith("${fault.owner} [") }
                ?.file ?: library
        PenpotFault(
            id = PenpotFault.id(fault.owner, fault.layer.lastOrNull().orEmpty(), fault.rule),
            file = file,
            layer = (listOf(fault.owner) + fault.layer).joinToString(" > "),
            problem = fault.message,
            isWarning = isUnfinished(fault.owner),
        )
    } +
        missing.map { screen ->
            val clicks: String = screen.clicks.joinToString("; ")
            PenpotFault(
                id = PenpotFault.id("missing", screen.name ?: clicks, "screen"),
                file = "",
                layer = "Missing screen > ${screen.name ?: "without a name"}",
                problem =
                    "Clicks ask for a screen that no board has yet: draw it and link them. " +
                        "The clicks: $clicks",
                isWarning = true,
            )
        }

/** What Penpot Blueprint says and the code doesn't have: a warning if the design can keep it. */
internal fun BlueprintDesign.asFaults(): List<PenpotFault> = notes.map { note ->
    PenpotFault(
        id = PenpotFault.id("blueprint", note.layer.substringAfterLast(" > "), "data"),
        file = note.file,
        layer = note.layer,
        problem = note.message,
        isWarning = !note.isFault,
    )
}

/** What a translation lacks: only what would be drawn wrong fails if it isn't [strict]. */
internal fun PenpotTranslationCheck.asFaults(strict: Boolean): List<PenpotFault> {
    fun fault(key: String, problem: String, isWarning: Boolean) =
        PenpotFault(
            id = PenpotFault.id("translation", language, key),
            file = "",
            layer = "Translation `$language` > $key",
            problem = problem,
            isWarning = isWarning,
        )
    return broken.map { (key, why) -> fault(key, "`$key` $why", isWarning = false) } +
        missing.map { (key, value) ->
            fault(key, "It has no translation of `${value.main}`", isWarning = !strict)
        } +
        unused.map { fault(it, "No screen has this string: remove it", isWarning = !strict) }
}
