package com.javiersc.penpot.gradle.plugin.internal

/**
 * What makes a composable a story of Storybook, for `com.javiersc.storybook`: its folder is its
 * group, as `Cards & lists/Rows` of `Cards & lists / Rows / card`.
 */
internal fun storyAnnotation(component: String): String =
    "@com.javiersc.storybook.StoryComponent(group = ${storyGroup(component).kotlinLiteral()})"

/** The folder of [component] in Storybook, empty if it has no group in Penpot. */
internal fun storyGroup(component: String): String =
    component.split("/").dropLast(1).joinToString("/") { it.trim() }
