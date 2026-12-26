package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponent
import com.javiersc.penpot.gradle.plugin.internal.PenpotVariant

/**
 * The variants that the composable of [component] tells apart by every combination of their values:
 * all of them, or the ones of each value of the property that is a sealed interface.
 */
internal class PenpotVariantGroups(
    val component: PenpotComponent,
    val groups: List<List<PenpotVariant>>,
)
