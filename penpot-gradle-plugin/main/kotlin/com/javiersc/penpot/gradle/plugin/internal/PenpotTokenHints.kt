package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.abs
import kotlinx.serialization.json.JsonPrimitive

/**
 * Which token of the design a value without one can have, to write it in the problem that says so:
 * the ones with that value in some theme, as `apply a spacing token to it: `space.sm` is 12`, or
 * the closest ones.
 */
internal class PenpotTokenHints(private val tokens: PenpotTokens) {

    /** What a value is, with the [types] of its tokens and their [description]. */
    enum class Kind(val description: String, val types: Set<String>) {
        Spacing("a spacing token", setOf("spacing", "dimension")),
        Size("a sizing token", setOf("sizing", "dimension")),
        Radius("a radius token", setOf("borderRadius")),
        Border("a border width token", setOf("borderWidth")),
        Color("a color token", setOf("color")),
        Typography("a typography token", setOf("typography")),
        Opacity("an opacity token", setOf("opacity", "number")),
    }

    private val themes = PenpotThemes(tokens)

    private val byKind: Map<Kind, Map<String, List<Any>>> by lazy {
        val all: List<PenpotToken> = tokens.sets.values.flatten().distinctBy { it.name }
        Kind.entries.associateWith { kind ->
            all.filter { it.type in kind.types }.associate { it.name to themes.valuesOf(it.name) }
        }
    }

    /** What to do with a [value] without a token, which is the one of [to]. */
    fun apply(kind: Kind, value: Double?, to: String = "it"): String {
        val action = "apply ${kind.description} to $to"
        if (value != null && value < 0 && kind == Kind.Spacing) {
            return "no token is negative, and a layer is never drawn over the padding of its board, " +
                "so make it 0 and take that padding off the board: give it to its other layers"
        }
        if (value == null || value < 0) return action
        val values: Map<String, Double> =
            byKind
                .getValue(kind)
                .mapNotNull { (name, all) ->
                    all.filterIsInstance<Double>()
                        .minByOrNull { abs(it - value) }
                        ?.let { name to it }
                }
                .toMap()
        val same: List<String> = values.filterValues { abs(it - value) <= Tolerance }.keys.toList()
        if (same.isNotEmpty()) return action + are(same, value.penpotFormat())
        val closest: List<String> =
            listOfNotNull(
                    values.entries.filter { it.value < value }.maxByOrNull { it.value },
                    values.entries.filter { it.value > value }.minByOrNull { it.value },
                )
                .map { (name, close) -> "`$name` (${close.penpotFormat()})" }
        if (closest.isEmpty()) return action
        val verb: String = if (closest.size == 1) "the closest is" else "the closest are"
        return "$action: none is ${value.penpotFormat()}, and $verb ${closest.joinToString(" and ")}"
    }

    /** The [token] is [value] in some theme, a number or a color as `#ffffff`. */
    fun isValue(token: String, value: JsonPrimitive): Boolean {
        val number: Double? = value.content.toDoubleOrNull()
        val color: Long? = value.content.removePrefix("#").toLongOrNull(HexRadix)
        return themes.valuesOf(token).any {
            if (number != null && it is Double) abs(it - number) <= Tolerance
            else color != null && it == (Opaque or color)
        }
    }

    /** What to do with a color without a token, as `#ffffff`, which is the one of [to]. */
    fun applyColor(value: String?, to: String = "it"): String {
        val action = "apply ${Kind.Color.description} to $to"
        val color: Long =
            value?.removePrefix("#")?.takeIf { it.length == HexLength }?.toLongOrNull(HexRadix)
                ?: return action
        val same: List<String> =
            byKind
                .getValue(Kind.Color)
                .filterValues { all -> all.any { it == (Opaque or color) } }
                .keys
                .toList()
        return if (same.isEmpty()) "$action: none is $value" else action + are(same, value)
    }

    private fun are(names: List<String>, value: String): String {
        val shown: List<String> = names.sorted().take(MostNames).map { "`$it`" }
        val more: String = if (names.size > MostNames) " and ${names.size - MostNames} more" else ""
        val verb: String = if (names.size == 1) "is" else "are"
        return ": ${shown.joinToString()}$more $verb $value"
    }

    private companion object {
        const val Tolerance: Double = 0.05
        const val MostNames: Int = 4
        const val HexLength: Int = 6
        const val HexRadix: Int = 16
        const val Opaque: Long = 0xFF000000
    }
}

/** A number as Penpot shows it, as `12` or `1.5`. */
internal fun Double.penpotFormat(): String =
    if (this % 1.0 == 0.0) toLong().toString()
    else toBigDecimal().stripTrailingZeros().toPlainString()
