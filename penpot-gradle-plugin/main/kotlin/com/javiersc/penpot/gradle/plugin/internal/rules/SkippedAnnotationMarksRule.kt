package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponent
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation

/**
 * The content of a component that isn't generated isn't checked, but a wrong mark in its annotation
 * is one that nobody reads.
 */
internal object SkippedAnnotationMarksRule : PenpotRule<PenpotComponent, PenpotComponentViolation> {

    override val id: String = "skipped-annotation-marks"

    override fun check(subject: PenpotComponent): List<PenpotComponentViolation> =
        AnnotationMarksRule.of(subject.name, subject)
}
