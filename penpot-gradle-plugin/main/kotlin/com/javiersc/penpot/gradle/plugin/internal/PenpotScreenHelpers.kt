package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

internal fun Double.format(): String =
    if (this == Math.rint(this)) toLong().toString() else toString()

internal fun JsonObject?.orEmptyObject(): JsonObject = this ?: JsonObject(emptyMap())

/** The number of parameters of a function type, as 1 for `((String) -> Unit)?`. */
internal fun functionArity(type: String): Int {
    var function: String = type.trim().removeSuffix("?").trim()
    if (function.startsWith("(") && function.endsWith(")") && function.indexOf("->") > 0) {
        val inner: String = function.substring(1, function.length - 1).trim()
        if (inner.startsWith("(")) function = inner
    }
    val parameters: String = function.substringAfter("(").substringBefore(") ->")
    return parameters.split(",").count { it.isNotBlank() }
}

/** The name of a component without its path, as `tag` for `Inputs / tag`. */
internal fun String.screenShortName(): String = substringAfterLast("/").trim()

/**
 * What the marks of a copy do: the [arguments] that it passes instead of the defaults of its
 * component, and the [modifiers] that the screen adds to it.
 */
internal class ScreenCopyBehavior(
    val arguments: Map<String, String>,
    val modifiers: List<String>,
    /** It scrolls horizontally in its place, with `@scroll: horizontal` in its name. */
    val scrolls: Boolean,
    /** It is a `@clickable: button`, which Enter can click. */
    val isButton: Boolean,
    /** It is the button that Enter clicks, with `@enter: submit`. */
    val submits: Boolean,
    /** The `@enter` that the field in its slot takes, as the one of a password. */
    val slotEnter: PenpotEnter?,
    /** What the keys of the marks in its name do, before the ones of its component. */
    val keys: List<PenpotKeyBinding>,
    /** The slots of its component whose content the focus skips. */
    val notFocusableSlots: Set<String>,
)

/** The number of the year of the months that a calendar is drawing. */
internal const val YearNumber: String = "year.toString()"

internal const val CalendarLibrary: String = "com.kizitonwose.calendar"
