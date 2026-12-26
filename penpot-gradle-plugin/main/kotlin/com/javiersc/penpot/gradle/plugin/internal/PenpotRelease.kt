package com.javiersc.penpot.gradle.plugin.internal

private val ReleaseTask: Regex = Regex("^publish|release|production", RegexOption.IGNORE_CASE)

/**
 * If one of the [tasks] that a build is asked for makes what the users take, as
 * `:app:assembleRelease`, `publish` or `jsBrowserProductionWebpack`: a part of the design with a
 * fault fails it, instead of being a box with its name.
 */
internal fun isPenpotRelease(tasks: List<String>): Boolean = tasks.any {
    ReleaseTask.containsMatchIn(it.substringAfterLast(":"))
}
