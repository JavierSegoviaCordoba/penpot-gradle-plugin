package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintDesign
import com.javiersc.penpot.gradle.plugin.internal.cli.CliFault
import com.javiersc.penpot.gradle.plugin.internal.cli.CliRepair
import java.text.Normalizer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.encodeToJsonElement

/** A fault of the design in `faults.json`, which `penpotAnalyze` leaves for the other tasks. */
@Serializable
internal data class PenpotFault(
    /** Its fixed name, which is the same in the next analysis, as `button-primary-color`. */
    val id: String,
    /** The name of its Penpot file, empty if the fault isn't of one, as in a translation. */
    val file: String,
    /** The layers down to the one with the fault, as `Button / Primary > label`. */
    val layer: String,
    val problem: String,
    /** What can be done with it. */
    val repair: CliRepair = CliRepair.ByHand,
    /** If it is only a warning, as in a screen under construction. */
    val isWarning: Boolean = false,
) {

    companion object {

        private val json = Json { encodeDefaults = true }

        /** The faults of the `faults.json` that `penpotAnalyze` left. */
        fun read(text: String): List<PenpotFault> = json.decodeFromString(text)

        fun write(faults: List<PenpotFault>): String = json.encodeToString(faults)

        fun element(faults: List<PenpotFault>): JsonElement = json.encodeToJsonElement(faults)

        /** The fault that `penpot-cli` found. */
        fun of(fault: CliFault): PenpotFault =
            PenpotFault(
                id = fault.id,
                file = fault.file.name,
                layer = fault.layer.path,
                problem = fault.problem,
                repair = fault.repair,
            )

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

/**
 * The faults that the rules of the generator find, whose components are in the file [library],
 * without the ones of values without a token that `penpot-cli` [told] too, as it can fix them.
 */
internal fun PenpotCheckedDesign.asFaults(
    library: String,
    told: Set<PenpotLayerProperty> = emptySet(),
): List<PenpotFault> =
    faults
        .filterNot { it.withoutToken.isNotEmpty() && told.containsAll(it.withoutToken) }
        .map { fault ->
            val file: String =
                boards
                    .firstOrNull {
                        it.name == fault.owner || it.name.startsWith("${fault.owner} [")
                    }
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
