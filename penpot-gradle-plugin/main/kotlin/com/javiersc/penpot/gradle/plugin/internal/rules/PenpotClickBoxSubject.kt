package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickEffects
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponent
import com.javiersc.penpot.gradle.plugin.internal.PenpotVariant

/** A component that is clicked whole, with what the effects of its click cover in each variant. */
internal class PenpotClickBoxSubject(
    val component: PenpotComponent,
    val looks: List<Pair<PenpotVariant, PenpotClickEffects.Look>>,
)
