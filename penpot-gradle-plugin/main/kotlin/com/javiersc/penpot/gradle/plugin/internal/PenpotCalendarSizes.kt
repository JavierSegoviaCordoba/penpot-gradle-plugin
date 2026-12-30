package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The calendars drawn in several sizes, as a month of a page, of a phone and of a date picker. The
 * composable of a calendar draws one design, with the sizes of its days, so each variant is a
 * calendar of its own: `Dates / month` is the one of the variant `default`, or the first one, and
 * `Dates / month phone` the one of `size=phone`. The smaller drawing of its `responsive` is one of
 * all of them, and its copies are the calendar that their screen has in its other widths.
 */
internal class PenpotCalendarSizes(design: JsonObject) {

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

    private val calendars: Map<String, Calendar> =
        design
            .child(Components)
            .orEmpty()
            .mapNotNull { (name, variants) ->
                val all: List<JsonObject> = variants.variants()
                val facts: PenpotFacts =
                    all.map { it.facts }.firstOrNull { !it.isEmpty } ?: return@mapNotNull null
                if (facts.calendar == null) return@mapNotNull null
                val scaled: PenpotStateVariant? = facts.scaled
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

    /** The components of the design with a component for each size. */
    val components: JsonObject =
        if (calendars.isEmpty()) design
        else
            named(parted(design)) { calendar, properties ->
                calendar.names[properties] ?: calendar.name
            }

    /** The screens of [file] with the copies of each size as the ones of its component. */
    fun screens(file: JsonObject): JsonObject {
        if (calendars.isEmpty()) return file
        val root: JsonObject = parted(file)
        val screens: List<JsonObject> = root.objects("screens")
        val sizes: Map<String?, Map<String, String>> =
            screens.groupBy { it.string("screen") }.mapValues { (_, boards) -> sizes(boards) }
        val named: List<JsonObject> = screens.map { screen ->
            val drawn: Map<String, String> = sizes[screen.string("screen")].orEmpty()
            named(screen) { calendar, properties ->
                calendar.names[properties] ?: drawn[calendar.name] ?: calendar.name
            }
        }
        return JsonObject(root + ("screens" to JsonArray(named)))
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

    /** The components of [file] with the ones of each calendar apart. */
    private fun parted(file: JsonObject): JsonObject {
        val all: Map<String, JsonElement> = file.child(Components).orEmpty()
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
        return JsonObject(file + (Components to JsonObject(parted)))
    }

    /**
     * [element] with the copies of the calendars named as [name] says, or itself without any: a big
     * design is not copied.
     */
    private fun named(
        element: JsonObject,
        name: (calendar: Calendar, properties: Map<String, String>) -> String,
    ): JsonObject {
        val calendar: Calendar? = element.string("component")?.let(calendars::get)
        val changed: Map<String, JsonElement> = buildMap {
            if (calendar != null) {
                val properties: Map<String, String> =
                    (element.child("properties") ?: element.child("variant")).values()
                put("component", JsonPrimitive(name(calendar, properties)))
            }
            element.forEach { (key, value) ->
                val named: JsonElement = namedValue(value, name)
                if (named !== value) put(key, named)
            }
        }
        return if (changed.isEmpty()) element else JsonObject(element + changed)
    }

    private fun namedValue(
        value: JsonElement,
        name: (calendar: Calendar, properties: Map<String, String>) -> String,
    ): JsonElement =
        when (value) {
            is JsonObject -> named(value, name)
            is JsonArray -> {
                val named: List<JsonElement> = value.map { namedValue(it, name) }
                if (named.zip(value).all { (new, old) -> new === old }) value else JsonArray(named)
            }
            is JsonPrimitive -> value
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
