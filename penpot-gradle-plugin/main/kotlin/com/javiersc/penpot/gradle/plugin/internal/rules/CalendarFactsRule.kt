package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotCalendarLayers
import com.javiersc.penpot.gradle.plugin.internal.PenpotCalendarView
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotFacts

/** A calendar is not clicked nor official, and has the layers of a calendar. */
internal object CalendarFactsRule : PenpotComponentCheck {

    override val id: String = "calendar-facts"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            val facts: PenpotFacts = subject.facts
            val view: PenpotCalendarView = facts.calendar ?: return@findings
            val written: String = PenpotFact.Calendar(view).said
            facts.all
                .filter { it is PenpotFact.Click || it is PenpotFact.Official }
                .forEach { other ->
                    violation(
                        PenpotComponentRule.Blueprint,
                        "it is `$written` and `${other.said}`: keep `$written`, as its " +
                            "days are clicked, not it",
                    )
                }
            val layers: PenpotCalendarLayers.Result =
                PenpotCalendarLayers.of(view, subject.component.variants.single().root)
            if (layers is PenpotCalendarLayers.Result.Wrong) {
                violation(PenpotComponentRule.Blueprint, layers.message)
            }
        }
}
