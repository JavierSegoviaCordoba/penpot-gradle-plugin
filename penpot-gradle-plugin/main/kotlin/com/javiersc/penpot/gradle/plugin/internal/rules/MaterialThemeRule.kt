package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotFact

/** An official component has a theme where it is the official one. */
internal object MaterialThemeRule : PenpotComponentCheck {

    override val id: String = "material-theme"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            subject.facts.material?.let { material ->
                if (subject.material3Group == null) {
                    violation(
                        PenpotComponentRule.Material,
                        "it is `${PenpotFact.Official(material).said}`, " +
                            "and the build doesn't say in which theme, nor has Material 3: add " +
                            "`material3(themeGroup = \"…\", theme = \"…\")` to `components {}` in " +
                            "`penpot {}`, with one of ${subject.themes.groupNames}, or remove it",
                    )
                }
            }
        }
}
