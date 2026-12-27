package com.javiersc.penpot.gradle.plugin.internal

/** How many letters to add, remove or change to write [key], whatever its spaces and hyphens. */
internal fun String.distanceTo(key: String): Int {
    val first: String = filter(Char::isLetter)
    val second: String = key.filter(Char::isLetter)
    var previous: List<Int> = (0..second.length).toList()
    first.forEachIndexed { row, letter ->
        val current: MutableList<Int> = mutableListOf(row + 1)
        second.forEachIndexed { column, other ->
            val change: Int = previous[column] + if (letter == other) 0 else 1
            current += minOf(change, previous[column + 1] + 1, current[column] + 1)
        }
        previous = current
    }
    return previous.last()
}
