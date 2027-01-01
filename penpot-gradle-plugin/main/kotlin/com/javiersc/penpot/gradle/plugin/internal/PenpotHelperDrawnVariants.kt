package com.javiersc.penpot.gradle.plugin.internal

/** Fails for a combination of variants that Penpot doesn't draw: see [requireDrawnVariants]. */
internal val RequireDrawn: String =
    """
    |/**
    | * Fails if Penpot doesn't draw [component] with the variants [asked], as another one would be seen
    | * in its place. Each one of [drawn] has some values of each variant: all their combinations are.
    | */
    |private fun requireDrawn(
    |    component: String,
    |    asked: List<Pair<String, Enum<*>>>,
    |    drawn: List<List<Set<Enum<*>>>>,
    |) {
    |    require(drawn.any { values -> asked.indices.all { asked[it].second in values[it] } }) {
    |        "`${'$'}component` isn't drawn in Penpot with " +
    |            asked.joinToString { (name, value) -> "${'$'}name = ${'$'}{value.name}" } +
    |            ". It is with " +
    |            drawn.joinToString("; ") { values ->
    |                asked.indices.joinToString { index ->
    |                    "${'$'}{asked[index].first} = ${'$'}{values[index].joinToString(" or ") { it.name }}"
    |                }
    |            } +
    |            ": ask for one of them, or draw it"
    |    }
    |}
    |"""
        .trimMargin()
