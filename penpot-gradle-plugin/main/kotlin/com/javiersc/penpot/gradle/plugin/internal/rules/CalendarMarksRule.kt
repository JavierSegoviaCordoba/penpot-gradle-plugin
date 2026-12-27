package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotCalendarLayers
import com.javiersc.penpot.gradle.plugin.internal.PenpotCalendarView
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.said

/** A `@calendar` is not clicked nor official, and has the layers of a calendar. */
internal object CalendarMarksRule : PenpotComponentCheck {

    override val id: String = "calendar-marks"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            val marks: PenpotMarks = subject.marks
            val view: PenpotCalendarView = marks.calendar ?: return@findings
            val mark: String = PenpotMarks.said(PenpotMarks.Calendar, view.value)
            listOf(
                    PenpotMarks.Clickable to marks.clickable,
                    PenpotMarks.Material to marks.material,
                )
                .filter { (_, value) -> value != null }
                .forEach { (other, _) ->
                    violation(
                        PenpotComponentRule.Annotations,
                        "it is `$mark` and `${PenpotMarks.said(other)}`: keep `$mark`, as its " +
                            "days are clicked, not it",
                    )
                }
            val layers: PenpotCalendarLayers.Result =
                PenpotCalendarLayers.of(view, subject.component.variants.single().root)
            if (layers is PenpotCalendarLayers.Result.Wrong) {
                violation(PenpotComponentRule.Annotations, layers.message)
            }
        }
}
