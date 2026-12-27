package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotCalendarView
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.said

/** A `@calendar` is drawn once, as its days have the variants. */
internal object CalendarVariantsRule : PenpotComponentCheck {

    override val id: String = "calendar-variants"

    override val stopsTheRest: Boolean = true

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            val view: PenpotCalendarView = subject.marks.calendar ?: return@findings
            val variants: Int = subject.component.variants.size
            if (variants > 1) {
                val mark: String = PenpotMarks.said(PenpotMarks.Calendar, view.value)
                violation(
                    PenpotComponentRule.Annotations,
                    "it is `$mark`, and it has $variants variants: draw one, as its " +
                        "days have the variants",
                )
            }
        }
}
