package com.javiersc.penpot.gradle.plugin.internal

/** The name of a mark, as `heat-map`. */
internal val CustomName: Regex = Regex("[a-z][a-z0-9]*(-[a-z0-9]+)*")

/**
 * The [names] of the marks that a project declares with `customMarks("heatmap")`, and the ones of
 * the bars, or it fails if one is a built-in mark or isn't a valid name.
 */
internal fun PenpotMarks.Companion.customMarks(names: List<String>): Set<String> =
    names
        .onEach { name ->
            val valid: String =
                name
                    .trim()
                    .lowercase()
                    .split(Regex("[^a-z0-9]+"))
                    .filter(String::isNotEmpty)
                    .joinToString("-")
            if (valid in PenpotMarkSets.Keys) {
                penpotFail(
                    "`$valid` is a name of the generator: remove it from `customMarks`, and give what is " +
                        "drawn by hand another one in Penpot Blueprint"
                )
            }
            if (!CustomName.matches(name)) {
                val example: String = valid.takeIf(CustomName::matches) ?: "map"
                penpotFail(
                    "`customMarks(\"$name\")` isn't a valid name: write the one of its `custom` in " +
                        "Penpot Blueprint in lowercase letters, digits and hyphens, and with a " +
                        "letter first, as `customMarks(\"$example\")`"
                )
            }
        }
        .toSet() + PenpotScreenReferences.BarMarks
