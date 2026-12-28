package com.javiersc.penpot.gradle.plugin.internal

/**
 * The annotation that puts the composable of [component] in Storybook, in the folder of its Penpot
 * group, as `Cards & lists/Rows` of `Cards & lists / Rows / card`.
 */
internal fun storyAnnotation(component: String): String {
    val group: String = component.split("/").dropLast(1).joinToString("/") { it.trim() }
    val escaped: String = group.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$")
    return "@com.javiersc.storybook.StoryComponent(group = \"$escaped\")"
}
