package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.FieldPlaceholder
import com.javiersc.penpot.gradle.plugin.internal.FieldValue
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.designNumber
import com.javiersc.penpot.gradle.plugin.internal.said

/** The smallest size of each text that gets smaller is a token, and not a larger one. */
internal object ShrinkRule : PenpotComponentCheck {

    override val id: String = "shrink"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            val edited: Set<String> =
                if (subject.marks.textField == null) emptySet()
                else setOf(FieldValue, FieldPlaceholder)
            for (text in subject.component.variants.flatMap { textsOf(it.root) }) {
                val token: String = text.shrink ?: continue
                val name: String = text.name.trim()
                val least: Double? = subject.themes.fontSize(token)
                val size: Double? = text.tokens["typography"]?.let(subject.themes::fontSize)
                val error: String? =
                    when {
                        name.lowercase() in edited ->
                            "it is the text of a field, which keeps its size: choose `ellipsis`"
                        least == null ->
                            "it isn't a typography token of the file: choose one whose size is the " +
                                "smallest one of the text"
                        size != null && least > size ->
                            "its size is ${least.designNumber()}, and the one of the text is " +
                                "${size.designNumber()}: choose a smaller one"
                        else -> null
                    }
                if (error != null) {
                    violation(
                        PenpotComponentRule.Annotations,
                        "text `$name` has `${PenpotMarks.said(PenpotMarks.Shrink, token)}`, and $error",
                    )
                }
            }
        }
}
