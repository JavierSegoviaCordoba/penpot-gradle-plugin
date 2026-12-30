package com.javiersc.penpot.gradle.plugin.internal.inspector

import com.javiersc.penpot.gradle.plugin.internal.storyId

/**
 * The address of the story of the composable [function] of [packageName] in [storybook]: the id is
 * the one that its annotation asks for, so nothing here depends on how Storybook makes the others.
 */
internal fun storyAddress(storybook: String, packageName: String, function: String): String =
    "${storybook.trimEnd('/')}/?path=/story/${storyId(packageName, function)}--story"
