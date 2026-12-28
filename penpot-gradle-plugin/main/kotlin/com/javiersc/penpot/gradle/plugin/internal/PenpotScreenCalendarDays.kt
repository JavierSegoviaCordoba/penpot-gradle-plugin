package com.javiersc.penpot.gradle.plugin.internal

import java.time.Month
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal fun PenpotScreenWriter.isYears(node: JsonObject): Boolean =
    node.child("copy") == null &&
        node.string("type") == "frame" &&
        PenpotMarks.ofBoard(node.strings("marks")).calendar == PenpotCalendarView.Year

internal fun PenpotScreenWriter.hasYears(node: JsonObject): Boolean =
    isYears(node) || (node.child("copy") == null && node.objects("children").any(::hasYears))

/**
 * The [board] of a screen with the years of a calendar, which scroll without an end in the height
 * that the other layers leave, so the screen itself doesn't scroll; null without them. The boards
 * around them fill it, and the paddings and the insets of the system bars and of the [bars] next to
 * them are their [yearPadding], so they scroll under the bars.
 */
internal fun PenpotScreenWriter.yearScroll(board: JsonObject, bars: String?): JsonObject? {
    if (!hasYears(board)) return null
    val padding: Map<String, MutableList<String>> =
        mapOf("top" to mutableListOf(), "bottom" to mutableListOf())
    val open: MutableSet<String> = mutableSetOf("top", "bottom")
    /** The height of a copy that only leaves the space of a bar, or null. */
    fun space(layer: JsonObject): String? {
        val marks: Set<String> = marks(layer)
        val inset: Boolean? = insets[layer]
        return when {
            BarInsetMark in marks && inset != null && bars != null ->
                "$bars.calculate${if (inset) "Top" else "Bottom"}Padding()"
            StatusBarMark in marks || NavigationBarMark in marks -> {
                val isTop: Boolean = StatusBarMark in marks
                val insets: String = if (isTop) "statusBars" else "navigationBars"
                val side: String = if (isTop) "Top" else "Bottom"
                imports += "androidx.compose.foundation.layout.WindowInsets"
                imports += "androidx.compose.foundation.layout.asPaddingValues"
                imports += "androidx.compose.foundation.layout.$insets"
                "WindowInsets.$insets.asPaddingValues().calculate${side}Padding()"
            }
            else -> null
        }
    }
    /** Takes the [padding] of the sides of [node] next to the years out of it. */
    fun take(node: JsonObject): JsonObject {
        val sides: JsonObject? = node.child("layoutPadding")
        val tokens: JsonObject? = node.child("appliedTokens")
        val taken: Set<String> =
            listOf("p1" to "top", "p3" to "bottom")
                .filter { (_, side) -> side in open }
                .onEach { (key, side) ->
                    spacing(node, key, sides?.double(key), "its $side padding")?.let {
                        padding.getValue(side) += it
                    }
                }
                .map { it.first }
                .toSet()
        return JsonObject(
            node +
                listOfNotNull(
                    sides?.let { "layoutPadding" to JsonObject(it - taken) },
                    tokens?.let { "appliedTokens" to JsonObject(it - taken) },
                    "layoutItemVSizing" to JsonPrimitive("fill"),
                )
        )
    }
    fun fill(node: JsonObject): JsonObject {
        if (isYears(node)) return take(node)
        val children: List<JsonObject> = node.objects("children")
        val index: Int = children.indexOfFirst(::hasYears)
        val removed: MutableSet<JsonObject> =
            java.util.Collections.newSetFromMap(java.util.IdentityHashMap())
        val filled: JsonObject = fill(children[index])
        if (node.string("layoutFlexDir") == "column") {
            val gap: String? = gap(node, vertical = true)
            fun side(name: String, layers: List<JsonObject>) {
                for (layer: JsonObject in layers.filter { it.flag("absolute") != true }) {
                    val space: String? = if (name in open) space(layer) else null
                    if (space == null) {
                        open -= name
                        return
                    }
                    removed += layer
                    padding.getValue(name) += listOfNotNull(gap, space)
                }
            }
            side("top", children.take(index).reversed())
            side("bottom", children.drop(index + 1))
        }
        val kept: List<JsonObject> = children.mapIndexedNotNull { position, child ->
            when {
                position == index -> filled
                child in removed -> null
                else -> child
            }
        }
        return take(JsonObject(node + ("children" to JsonArray(kept))))
    }
    val result: JsonObject = fill(board)
    val sides: List<String> =
        padding.entries
            .filter { it.value.isNotEmpty() }
            .map { (side, values) -> "$side = ${values.joinToString(" + ")}" }
    yearPadding = null
    if (sides.isNotEmpty()) {
        imports += "androidx.compose.foundation.layout.PaddingValues"
        yearPadding = "PaddingValues(${sides.joinToString()})"
    }
    return result
}

/** The column of a screen with the years of a calendar: see [yearScroll]. */
internal fun PenpotScreenWriter.yearsColumnCode(
    board: JsonObject,
    modifier: String,
    style: List<String>,
    bars: String?,
    size: List<String>?,
): String =
    frame(
        composable = "Column",
        modifier = modifier,
        modifiers =
            (size ?: listOf("fillMaxSize()")) +
                style +
                padding(board) +
                listOfNotNull(bars?.let(::barsPadding)),
        arguments = arrangement(board, vertical = true),
        children =
            if (bars == null) children(board)
            else board.objects("children").filter { it.flag("absolute") != true },
        parent = ScreenParent.Column,
        indent = 1,
    )

/** The days that the copy [node] of the calendar [api] draws, in its rows. */
internal fun PenpotScreenWriter.drawnDays(
    node: JsonObject,
    api: PenpotCalendarApi,
): List<DrawnDay> {
    fun rows(layer: JsonObject): List<List<JsonObject>> {
        if (layer.flag("hidden") == true) return emptyList()
        val days: List<JsonObject> =
            layer.objects("children").filter {
                it.child("copy")?.string("component") == api.item.penpotName
            }
        return if (days.isNotEmpty()) listOf(days) else layer.objects("children").flatMap(::rows)
    }
    val number: String? = api.itemParameters.firstOrNull { it.name == null }?.parameter?.layer
    return rows(node).flatMap { days ->
        days.mapIndexed { column, day ->
            val text: JsonObject? =
                number?.let { findLayer(day, it) }?.takeIf { it.flag("hidden") != true }
            DrawnDay(day, column, text?.string("text")?.trim()?.toIntOrNull())
        }
    }
}

/** The names of the days of the week that a copy draws, from its first column. */
internal fun PenpotScreenWriter.drawnWeekdays(
    node: JsonObject,
    api: PenpotCalendarApi,
): List<String> {
    if (api.view == PenpotCalendarView.Month) {
        fun row(layer: JsonObject): List<String>? {
            val children: List<JsonObject> = layer.objects("children")
            // The weekend may be in a board, as in [PenpotCalendarLayers.weekdayTexts]
            val texts: List<JsonObject> = children.flatMap { child ->
                if (child.string("type") == "text") listOf(child)
                else child.objects("children").filter { it.string("type") == "text" }
            }
            val isRow: Boolean = children.size > 1 && texts.size == PenpotCalendarLayers.DaysOfWeek
            return if (isRow) texts.map { it.string("text").orEmpty() }
            else children.firstNotNullOfOrNull(::row)
        }
        return row(node).orEmpty()
    }
    val layer: String =
        api.itemParameters
            .firstOrNull { it.name == PenpotCalendarParameter.Weekday }
            ?.parameter
            ?.layer ?: return emptyList()
    return drawnDays(node, api).map { findLayer(it.node, layer)?.string("text").orEmpty() }
}

/** `DayOfWeek.MONDAY`, the first day of the week of the sample. */
internal fun PenpotScreenWriter.firstDayOfWeek(sunday: Boolean): String {
    generator.sampleImports += "kotlinx.datetime.DayOfWeek"
    return "firstDayOfWeek = DayOfWeek.${if (sunday) "SUNDAY" else "MONDAY"}"
}

/**
 * The arguments of the days of a calendar, functions of their date whose sample has the values of
 * the design: the ones of [months], each one with its days by number.
 */
internal fun PenpotScreenWriter.dayArguments(
    api: PenpotCalendarApi,
    path: List<String>,
    months: List<List<Pair<Int, JsonObject>>>,
): List<String> {
    val isMonths: Boolean = api.view == PenpotCalendarView.Months
    val date: String = if (isMonths) "month" else "date"
    val dateType: String = if (isMonths) "YearMonth" else "LocalDate"
    val subject: String = if (isMonths) "month.month.ordinal + 1" else "date.day"
    return api.itemParameters.mapNotNull { calendar ->
        val name: String = calendar.name ?: return@mapNotNull null
        if (name == PenpotCalendarParameter.Weekday) return@mapNotNull null
        val parameter: PenpotComponentParameter = calendar.parameter
        literal++
        val values: List<List<Pair<Int, String>>> = months.map { days ->
            days.mapNotNull { (number, node) ->
                val copy: JsonObject = node.child("copy")!!
                (argument(node, copy, api.item, parameter, path + name, indent = 0)
                        ?: parameter.default)
                    ?.let { number to it }
            }
        }
        literal--
        if (values.any { it.isEmpty() }) return@mapNotNull null
        if (values.flatten().all { it.second == parameter.default }) return@mapNotNull null
        val leaf =
            ScreenLeaf(
                path = path,
                local = name,
                type = calendar.type,
                sample = withStringsOutside(PenpotCalendarSamples.function(date, subject, values)),
                imports = parameter.imports + "kotlinx.datetime.$dateType",
            )
        "$name = ${placeholder(leaf)}"
    }
}

/** The arguments of the clicks of the days, with their link if all of them have one. */
internal fun PenpotScreenWriter.dayClicks(
    api: PenpotCalendarApi,
    path: List<String>,
    days: List<JsonObject>,
): List<String> {
    val isMonths: Boolean = api.view == PenpotCalendarView.Months
    val dateType: String = if (isMonths) "YearMonth" else "LocalDate"
    val imports: Set<String> = setOf("kotlinx.datetime.$dateType")
    val click: String = if (isMonths) "onMonthClick" else "onDayClick"
    val enabled: String = if (isMonths) "isMonthEnabled" else "isDayEnabled"
    val clickLeaf = ScreenLeaf(path, click, "(($dateType) -> Unit)?", "{}", imports)
    val enabledLeaf = ScreenLeaf(path, enabled, "($dateType) -> Boolean", "{ true }", imports)
    val links: List<PenpotClickLink> =
        days.mapNotNull { link(it, clickLeaf) }.distinctBy { it.screen }
    if (links.size == 1) {
        variantClicks += clickLeaf.key
        variantLinks[clickLeaf.key] = links.single()
    } else if (links.size > 1) {
        generator.warnings +=
            "$label: the days of `${path.joinToString(" › ")}` link to ${links.joinToString(" and ")}, so a click on one goes nowhere in its sample"
    }
    return listOf(
        "$click = ${placeholder(clickLeaf)}",
        "$enabled = ${placeholder(enabledLeaf)}",
    )
}
