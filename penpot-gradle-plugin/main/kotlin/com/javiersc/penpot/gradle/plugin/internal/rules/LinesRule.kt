package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.FieldPlaceholder
import com.javiersc.penpot.gradle.plugin.internal.FieldValue
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks

/** The text of each `@lines` is one of the component. */
internal object LinesRule : PenpotComponentCheck {

    override val id: String = "lines"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            // The lines of the texts of a field are what its user writes
            val edited: Set<String> =
                if (subject.marks.textField == null) emptySet()
                else setOf(FieldValue, FieldPlaceholder)
            val names: List<String> =
                subject.component.variants
                    .flatMap { textsOf(it.root) }
                    .map { it.name.trim() }
                    .distinct()
                    .filterNot { it.lowercase() in edited }
            fun error(layer: String?): String? {
                val written: String = names.joinToString(" or ") { "`$it`" }
                return when {
                    names.isEmpty() -> "it has no texts: remove the mark"
                    layer == null && names.size > 1 ->
                        "it has several texts: say which one, as " +
                            "`${PenpotMarks.linesMark(count = 2, names.first())}`, with $written"
                    layer != null && layer !in names -> "there is no text `$layer`: write $written"
                    else -> null
                }
            }
            subject.marks.maxLines.forEach { lines ->
                error(lines.layer)?.let {
                    violation(
                        PenpotComponentRule.Annotations,
                        "the annotation has `${PenpotMarks.linesMark(lines.count, lines.layer)}`, " +
                            "and $it",
                    )
                }
            }
            subject.linesOfCopies.forEach { layer ->
                error(layer)?.let {
                    violation(
                        PenpotComponentRule.Annotations,
                        "a copy has `${PenpotMarks.linesMark(count = 2, layer)}` in its name, or " +
                            "another number of lines, and $it",
                    )
                }
            }
        }
}
