package com.javiersc.penpot.gradle.plugin.internal

/** The names of a design in the paths of its files. */
internal object PenpotDesignJson {

    /** A Penpot name in a path, as `inputs-controls` for `Inputs & controls`. */
    fun slug(name: String): String =
        name
            .lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter(String::isNotEmpty)
            .joinToString("-")
}
