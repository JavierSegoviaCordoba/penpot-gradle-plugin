package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.FieldPlaceholder
import com.javiersc.penpot.gradle.plugin.internal.FieldValue
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotShape
import com.javiersc.penpot.gradle.plugin.internal.designNumber
import com.javiersc.penpot.gradle.plugin.internal.said

/** The text of each `@shrink` is one of the component, and its smallest size is smaller. */
internal object ShrinkRule : PenpotComponentCheck {

    override val id: String = "shrink"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            val texts: List<PenpotShape> = subject.component.variants.flatMap { textsOf(it.root) }
            val edited: Set<String> =
                if (subject.marks.textField == null) emptySet()
                else setOf(FieldValue, FieldPlaceholder)
            subject.marks.shrinks.forEach { shrink ->
                val found: List<PenpotShape> = texts.filter { it.name.trim() == shrink.layer }
                val size: Double? = subject.themes.fontSize(shrink.token)
                val sizes: List<Double> = found.mapNotNull { text ->
                    text.tokens["typography"]?.let(subject.themes::fontSize)
                }
                val error: String? =
                    when {
                        found.isEmpty() ->
                            "there is no text `${shrink.layer}`: write " +
                                texts
                                    .map { it.name.trim() }
                                    .distinct()
                                    .joinToString(" or ") {
                                        "`$it`"
                                    }
                        shrink.layer.lowercase() in edited ->
                            "`${shrink.layer}` is the text of a field, which keeps its size: " +
                                "remove it"
                        size == null ->
                            "`${shrink.token}` isn't a typography token of the file: write one " +
                                "whose size is the smallest one of the text"
                        sizes.all { it <= size } ->
                            "`${shrink.token}` has a size of ${size.designNumber()}, and the text one of " +
                                "${sizes.max().designNumber()}: write a token with a smaller one"
                        else -> null
                    }
                if (error != null) {
                    violation(
                        PenpotComponentRule.Annotations,
                        "the component has " +
                            "`${PenpotMarks.said(PenpotMarks.Shrink, shrink.value)}`, and $error",
                    )
                }
            }
        }
}
