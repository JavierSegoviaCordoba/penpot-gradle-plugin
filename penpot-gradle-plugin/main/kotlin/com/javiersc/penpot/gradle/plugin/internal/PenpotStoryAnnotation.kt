package com.javiersc.penpot.gradle.plugin.internal

/**
 * What makes the composable [function] of [component] a story of Storybook, for
 * `com.javiersc.storybook`: its folder is its group, as `Cards & lists/Rows` of `Cards & lists /
 * Rows / card`, and its id is the one that the links to it have.
 */
internal fun storyAnnotation(component: String, packageName: String, function: String): String {
    val group: String = storyGroup(component)
    val arguments: List<String> =
        listOfNotNull(
            "group = ${group.kotlinLiteral()}".takeIf { group.isNotEmpty() },
            "id = ${storyId(packageName, function).kotlinLiteral()}",
        )
    return "@com.javiersc.storybook.StoryComponent(${arguments.joinToString()})"
}

/** The folder of [component] in Storybook, empty if it has no group in Penpot. */
internal fun storyGroup(component: String): String =
    component.split("/").dropLast(1).joinToString("/") { it.trim() }

/** The id of the story of [function], as `com-example-design-rowscard`, which no other one has. */
internal fun storyId(packageName: String, function: String): String =
    "$packageName.$function"
        .lowercase()
        .split(NoLetterNorDigit)
        .filter { it.isNotEmpty() }
        .joinToString("-")

private val NoLetterNorDigit: Regex = Regex("""[^\p{L}\p{Nd}]+""")
