package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The calendars drawn in several sizes, as a month of a page, of a phone and of a date picker. The
 * composable of a calendar draws one design, with the sizes of its days, so each variant is a
 * calendar of its own: `Dates / month` is the one of the variant `default`, or the first one, and
 * `Dates / month phone` the one of `size=phone`. The smaller drawing of `@scaled` is one of all of
 * them, and its copies are the calendar that their screen has in its other widths.
 */
internal class PenpotCalendarSizes(componentsJson: String, customMarks: Set<String>) {

    /** A calendar with several sizes. */
    private class Calendar(
        val name: String,
        /** The name of the calendar of each variant, by its properties. */
        val names: Map<Map<String, String>, String>,
        val scaled: PenpotStateVariant?,
    ) {
        fun isScaled(properties: Map<String, String>): Boolean =
            scaled != null && properties[scaled.property] == scaled.drawn
    }

    private val components: JsonObject = Json.parseToJsonElement(componentsJson) as JsonObject

    private val calendars: Map<String, Calendar> =
        components
            .child(Components)
            .orEmpty()
            .mapNotNull { (name, variants) ->
                val all: List<JsonObject> = variants.variants()
                val marks: PenpotMarks =
                    all.firstNotNullOfOrNull { it.string("annotation") }
                        ?.let { PenpotMarks(it, customMarks) } ?: return@mapNotNull null
                if (marks.calendar == null) return@mapNotNull null
                val scaled: PenpotStateVariant? = marks.scaled
                val drawn: List<Map<String, String>> =
                    all.map { it.child("properties").values() }
                        .filterNot { scaled != null && it[scaled.property] == scaled.drawn }
                if (drawn.size <= 1) return@mapNotNull null
                val main: Map<String, String> =
                    drawn.firstOrNull { it.values.all { value -> value.trim() == Default } }
                        ?: drawn.first()
                val names: Map<Map<String, String>, String> = drawn.associateWith { properties ->
                    if (properties == main) name
                    else "$name ${properties.values.joinToString(" ") { it.trim() }}"
                }
                Calendar(name, names, scaled)
            }
            .associateBy { it.name }

    /** The component of Penpot with each calendar, by the name of the one of each size. */
    val mains: Map<String, String> =
        calendars.values
            .flatMap { calendar -> calendar.names.values.map { it to calendar.name } }
            .toMap()

    /** The components with a component for each size. */
    val componentsJson: String =
        if (calendars.isEmpty()) componentsJson
        else {
            val parted: JsonObject = parted(components, variants = Components)
            named(parted) { calendar, properties -> calendar.names[properties] ?: calendar.name }
                .toString()
        }

    /** The screens of [json] with the copies of each size as the ones of its component. */
    fun screens(json: String): String {
        if (calendars.isEmpty()) return json
        val root: JsonObject = parted(Json.parseToJsonElement(json) as JsonObject, Components)
        val screens: List<JsonObject> = root.objects("screens")
        val sizes: Map<String?, Map<String, String>> =
            screens.groupBy { it.string("screen") }.mapValues { (_, boards) -> sizes(boards) }
        val named: List<JsonElement> = screens.map { screen ->
            val drawn: Map<String, String> = sizes[screen.string("screen")].orEmpty()
            named(screen) { calendar, properties ->
                calendar.names[properties] ?: drawn[calendar.name] ?: calendar.name
            }
        }
        return JsonObject(root + ("screens" to JsonArray(named))).toString()
    }

    /** The calendar of each component that the [boards] of a screen draw in its own size. */
    private fun sizes(boards: List<JsonObject>): Map<String, String> {
        val found: MutableMap<String, String> = mutableMapOf()
        boards.forEach { board ->
            named(board) { calendar, properties ->
                calendar.names[properties]?.also { found.putIfAbsent(calendar.name, it) }
                    ?: calendar.name
            }
        }
        return found
    }

    /** The [variants] of [json] with the ones of each calendar apart. */
    private fun parted(json: JsonObject, variants: String): JsonObject {
        val all: Map<String, JsonElement> = json.child(variants).orEmpty()
        val parted: Map<String, JsonElement> =
            all.flatMap { (name, mains) ->
                    val calendar: Calendar = calendars[name] ?: return@flatMap listOf(name to mains)
                    fun properties(main: JsonObject): Map<String, String> =
                        (main.child("properties") ?: main.child("copy")?.child("properties"))
                            .values()
                    val scaled: List<JsonObject> =
                        mains.variants().filter { calendar.isScaled(properties(it)) }
                    calendar.names.map { (size, own) ->
                        val drawn: List<JsonObject> =
                            mains.variants().filter { properties(it) == size }
                        own to JsonArray(drawn + scaled)
                    }
                }
                .toMap()
        return JsonObject(json + (variants to JsonObject(parted)))
    }

    /** [element] with the copies of the calendars named as [name] says. */
    private fun named(
        element: JsonElement,
        name: (calendar: Calendar, properties: Map<String, String>) -> String,
    ): JsonElement =
        when (element) {
            is JsonArray -> JsonArray(element.map { named(it, name) })
            is JsonObject -> {
                val calendar: Calendar? = element.string("component")?.let(calendars::get)
                val own: JsonObject =
                    if (calendar == null) element
                    else {
                        val properties: Map<String, String> =
                            (element.child("properties") ?: element.child("variant")).values()
                        JsonObject(
                            element + ("component" to JsonPrimitive(name(calendar, properties)))
                        )
                    }
                JsonObject(own.mapValues { named(it.value, name) })
            }
            else -> element
        }

    private fun JsonElement.variants(): List<JsonObject> =
        (this as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

    private fun JsonObject?.values(): Map<String, String> =
        this?.mapValues { (_, value) -> (value as? JsonPrimitive)?.content.orEmpty() }.orEmpty()

    private companion object {
        const val Components: String = "components"
        const val Default: String = "default"
    }
}
