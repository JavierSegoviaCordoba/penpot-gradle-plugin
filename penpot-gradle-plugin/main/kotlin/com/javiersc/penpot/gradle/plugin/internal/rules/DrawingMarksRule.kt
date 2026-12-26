package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawnComponent
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks

/** An icon or an image can only be skipped: it has no click nor text. */
internal object DrawingMarksRule : PenpotRule<PenpotDrawnComponent, PenpotComponentViolation> {

    override val id: String = "drawing-marks"

    override fun check(subject: PenpotDrawnComponent): List<PenpotComponentViolation> {
        val errors: List<String> = subject.drawings.flatMap { it.marks.errors }
        val marks: List<String> =
            subject.drawings
                .flatMap { it.marks.marks }
                .distinct()
                .map { mark ->
                    if (mark == PenpotMarks.mark(PenpotMarks.Codegen, "skip")) {
                        "the annotation of some variants has `$mark`: add it to every variant, or " +
                            "remove it"
                    } else {
                        "the annotation has `$mark`, which is for a component that isn't an icon " +
                            "nor an image: remove it"
                    }
                }
        return (errors.distinct() + marks).map {
            PenpotComponentViolation(subject.name, PenpotComponentRule.Annotations, it)
        }
    }
}
