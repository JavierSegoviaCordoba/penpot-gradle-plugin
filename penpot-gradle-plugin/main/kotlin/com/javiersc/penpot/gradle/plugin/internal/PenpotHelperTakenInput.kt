package com.javiersc.penpot.gradle.plugin.internal

/**
 * What a field takes of what is typed or pasted in it, from its keyboard: one of numbers takes only
 * digits. Its keyboard says it, and not the type of the component, so a copy with another keyboard
 * takes what that one writes.
 *
 * The field has a `TextFieldValue`, as its caller has its text as a `String`, and an
 * `InputTransformation` is only for the ones with a `TextFieldState`.
 */
internal val TakenInput: String =
    """
    |/**
    | * What a field that shows [shown] takes of [typed], from its keyboard: with the one of numbers
    | * only digits, with the one of decimals a separator too, and with the one of phones `+`, `(`,
    | * `)`, `-` and spaces. The other ones take everything.
    | *
    | * What was already there stays as it is, as only what is typed or pasted is looked at, and the
    | * cursor stays after what is taken of it. If nothing is, nothing changes.
    | */
    |private fun takenInput(
    |    shown: TextFieldValue,
    |    typed: TextFieldValue,
    |    keyboard: KeyboardType,
    |): TextFieldValue {
    |    val old: String = shown.text
    |    val new: String = typed.text
    |    if (new == old) return typed
    |    var start: Int = shown.selection.min
    |    var after: Int = old.length - shown.selection.max
    |    val replacesSelection: Boolean =
    |        new.length >= start + after &&
    |            new.startsWith(old.take(start)) &&
    |            new.endsWith(old.takeLast(after))
    |    if (!replacesSelection) {
    |        start = new.commonPrefixWith(old).length
    |        after = minOf(new.commonSuffixWith(old).length, minOf(new.length, old.length) - start)
    |    }
    |    val end: Int = new.length - after
    |    val written: String = new.substring(start, end)
    |    val isTaken: (Int) -> Boolean =
    |        when (keyboard) {
    |            KeyboardType.Number -> { index -> new[index].isDigit() }
    |            KeyboardType.Decimal -> {
    |                // `1.234,5` has its decimals after the last one, and `1.234.567` has none
    |                val last: Int = written.indexOfLast { it in ".," }
    |                val hasDecimals: Boolean =
    |                    last >= 0 &&
    |                        written.count { it == written[last] } == 1 &&
    |                        (new.take(start) + new.takeLast(after)).none { it in ".," }
    |                ({ index -> new[index].isDigit() || hasDecimals && index == start + last })
    |            }
    |            KeyboardType.Phone -> { index -> new[index].isDigit() || new[index] in "+()- " }
    |            else -> return typed
    |        }
    |    val taken: List<Int> = (start until end).filter(isTaken)
    |    if (taken.size == written.length) return typed
    |    if (taken.isEmpty()) return shown
    |    fun moved(offset: Int): Int = offset - (start until minOf(offset, end)).count { it !in taken }
    |    return TextFieldValue(
    |        text = new.take(start) + taken.map { new[it] }.joinToString("") + new.takeLast(after),
    |        selection = TextRange(moved(typed.selection.start), moved(typed.selection.end)),
    |    )
    |}
    |"""
        .trimMargin()

internal val TakenInputImports: List<String> =
    listOf(
        "androidx.compose.ui.text.TextRange",
        "androidx.compose.ui.text.input.KeyboardType",
        "androidx.compose.ui.text.input.TextFieldValue",
    )
