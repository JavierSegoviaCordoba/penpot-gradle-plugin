package com.javiersc.penpot.gradle.plugin.internal

/** The code of a helper made from another one: a change that finds nothing is never silent. */
internal fun String.changing(old: String, new: String): String {
    check(old in this) { "The helper doesn't have the code to change: $old" }
    return replace(old, new)
}
